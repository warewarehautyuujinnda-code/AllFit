import { execFile } from 'node:child_process';
import { promisify } from 'node:util';
import { parseCodex } from './evaluate.mjs';
import { classifyFiles } from './policy.mjs';

const MARK = '<!-- merge-gate -->';
const BOT = 'github-actions[bot]';
const WORKFLOW = 'actions/workflows/build-apk.yml';
const POLL_MS = 15_000;
const POLL_LIMIT = 80; // 20分

/** `gh api` を呼ぶ関数を作る。paginate は全ページを1つの配列にまとめる。 */
export function createGh(repo) {
  const exec = promisify(execFile);
  return async (path, { method, body, paginate, raw } = {}) => {
    const args = ['api', path === 'graphql' ? path : `repos/${repo}/${path}`];
    if (method) args.push('-X', method);
    if (paginate) args.push('--paginate', '--slurp');
    if (raw) args.push('-H', 'Accept: application/vnd.github.raw+json');
    if (body) args.push('--input', '-');
    const running = exec('gh', args, { encoding: 'utf8', maxBuffer: 64 * 1024 * 1024 });
    running.child.stdin.end(body ? JSON.stringify(body) : undefined);
    const { stdout } = await running;
    if (raw) return stdout;
    const json = stdout.trim() ? JSON.parse(stdout) : {};
    return paginate ? json.flat() : json;
  };
}

function latestBuild(checkRuns) {
  const last = checkRuns
    .filter((r) => r.name === 'build' && r.app?.slug === 'github-actions')
    .sort((a, b) => Date.parse(a.started_at) - Date.parse(b.started_at))
    .at(-1);
  if (!last) return 'missing';
  if (last.status !== 'completed') return 'pending';
  return last.conclusion === 'success' ? 'success' : 'failure';
}

// main の結果は main の実行だけで判断する。コミットで探すと、同じコミットから切った
// ブランチのビルド（試用版）の成功が、main の失敗を隠してしまう。
const stateOfRun = (run) => {
  if (!run) return 'missing';
  if (run.status !== 'completed') return 'pending';
  return run.conclusion === 'success' ? 'success' : 'failure';
};

export function createApi({ gh, repo, sleep = (ms) => new Promise((r) => setTimeout(r, ms)) }) {
  const buildOf = async (ref) =>
    latestBuild((await gh(`commits/${ref}/check-runs?check_name=build&per_page=100`)).check_runs);

  const mainBuildOf = async () => {
    const { sha } = await gh('commits/main');
    const { workflow_runs: runs } = await gh(`${WORKFLOW}/runs?branch=main&head_sha=${sha}&per_page=1`);
    return stateOfRun(runs[0]);
  };

  const aiReviewOf = async (sha) => {
    const { statuses } = await gh(`commits/${sha}/status?per_page=100`);
    const state = statuses.find((s) => s.context === 'ai-review')?.state;
    if (!state) return 'missing';
    return state === 'success' || state === 'pending' ? state : 'failure';
  };

  const contentOf = async (path, ref) => {
    try {
      const encoded = path.split('/').map(encodeURIComponent).join('/');
      return await gh(`contents/${encoded}?ref=${ref}`, { raw: true });
    } catch {
      return null; // 読めないものは classifyFiles が本人確認に回す
    }
  };

  const changedFile = async (f, baseSha, headSha) => {
    const read = f.filename.startsWith('app/src/main/') && f.filename.endsWith('.kt');
    return {
      filename: f.filename,
      previousFilename: f.previous_filename,
      status: f.status,
      before: read && f.status !== 'added' ? await contentOf(f.previous_filename ?? f.filename, baseSha) : null,
      after: read && f.status !== 'removed' ? await contentOf(f.filename, headSha) : null,
    };
  };

  return {
    async listCandidates() {
      const pulls = await gh('pulls?state=open&base=main&per_page=100', { paginate: true });
      const found = [];
      for (const p of pulls) if ((await aiReviewOf(p.head.sha)) === 'success') found.push(p.number);
      return found;
    },

    async snapshot(number) {
      const pull = await gh(`pulls/${number}`);
      const headSha = pull.head.sha;
      const [owner, name] = repo.split('/');
      const [compare, files, build, aiReview, mainBuild, comments, threads] = await Promise.all([
        gh(`compare/main...${headSha}`),
        gh(`pulls/${number}/files?per_page=100`, { paginate: true }),
        buildOf(headSha),
        aiReviewOf(headSha),
        mainBuildOf(),
        gh(`issues/${number}/comments?per_page=100`, { paginate: true }),
        gh('graphql', { body: {
          query: `query($owner:String!,$name:String!,$number:Int!){repository(owner:$owner,name:$name){pullRequest(number:$number){
            reviewThreads(first:100){pageInfo{hasNextPage} nodes{isResolved}}}}}`,
          variables: { owner, name, number },
        } }),
      ]);
      const changed = [];
      for (const f of files) changed.push(await changedFile(f, compare.merge_base_commit.sha, headSha));
      const { pageInfo, nodes } = threads.data.repository.pullRequest.reviewThreads;
      return {
        base: pull.base.ref,
        sameRepo: pull.head.repo?.full_name === repo,
        draft: pull.draft,
        labels: pull.labels.map((l) => l.name),
        headSha,
        behindBy: compare.behind_by,
        build,
        aiReview,
        mainBuild,
        codex: parseCodex(comments.map((c) => ({ login: c.user?.login, body: c.body ?? '' }))),
        unresolvedThreads: nodes.filter((t) => !t.isResolved).length,
        threadsComplete: !pageInfo.hasNextPage,
        filesComplete: files.length === pull.changed_files,
        humanReasons: classifyFiles(changed),
      };
    },

    async comment(number, text) {
      const body = `${MARK}\n${text}`;
      const comments = await gh(`issues/${number}/comments?per_page=100`, { paginate: true });
      const mine = comments.find((c) => c.user?.login === BOT && c.body?.startsWith(MARK));
      if (mine?.body === body) return;
      if (mine) await gh(`issues/comments/${mine.id}`, { method: 'PATCH', body: { body } });
      else await gh(`issues/${number}/comments`, { method: 'POST', body: { body } });
    },

    async merge(number, sha) {
      const result = await gh(`pulls/${number}/merge`, { method: 'PUT', body: { sha, merge_method: 'merge' } });
      return result.sha;
    },

    // GITHUB_TOKEN でのマージでは push のワークフローが動かないため、自分で起動する
    async buildMain(sha) {
      await gh(`${WORKFLOW}/dispatches`, { method: 'POST', body: { ref: 'main' } });
      for (let i = 0; i < POLL_LIMIT; i++) {
        await sleep(POLL_MS);
        const [run] = (await gh(`${WORKFLOW}/runs?event=workflow_dispatch&head_sha=${sha}&per_page=1`)).workflow_runs;
        if (run?.status === 'completed') {
          return ['success', 'cancelled'].includes(run.conclusion) ? run.conclusion : 'failure';
        }
        // 起動より先に main が進んでいたら、新しい方のビルドに任せる
        if (!run && (await gh('commits/main')).sha !== sha) return 'cancelled';
      }
      return 'failure';
    },

    async openIssue(title, body) {
      await gh('issues', { method: 'POST', body: { title, body } });
    },
  };
}
