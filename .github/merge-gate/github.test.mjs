import test from 'node:test';
import assert from 'node:assert/strict';
import { createApi } from './github.mjs';

const UI = 'app/src/main/java/com/hinata/fitlog/ui/home/WeightChart.kt';
const run = (o) => ({ app: { slug: 'github-actions' }, name: 'build', status: 'completed', conclusion: 'success', started_at: '2026-01-01T00:00:00Z', ...o });

function setup(over = {}) {
  const sent = [];
  const replies = {
    'pulls/1': { number: 1, draft: false, changed_files: 1, labels: [{ name: 'bug' }],
      head: { sha: 'abc', repo: { full_name: 'o/r' } }, base: { ref: 'main' } },
    'pulls/1/files': [{ filename: UI, status: 'modified' }],
    'compare/main...abc': { behind_by: 0, merge_base_commit: { sha: 'base' } },
    'commits/abc/check-runs': { check_runs: [run()] },
    'commits/main': { sha: 'm' },
    'actions/workflows/build-apk.yml/runs?branch=main&head_sha=m&per_page=1': { workflow_runs: [{ status: 'completed', conclusion: 'success' }] },
    'commits/abc/status': { statuses: [{ context: 'ai-review', state: 'success' }] },
    'issues/1/comments': [],
    graphql: { data: { repository: { pullRequest: { reviewThreads: { pageInfo: { hasNextPage: false }, nodes: [{ isResolved: true }, { isResolved: false }] } } } } },
    [`contents/${UI}?ref=base`]: 'old', [`contents/${UI}?ref=abc`]: 'new',
    ...over,
  };
  const gh = async (path, opts = {}) => {
    if (opts.method) sent.push([opts.method, path, opts.body]);
    const key = [path, path.split('?')[0]].find((k) => k in replies);
    if (key === undefined) { if (opts.method) return {}; throw new Error(`HTTP 404: ${path}`); }
    const r = replies[key];
    return typeof r === 'function' ? r() : r;
  };
  return { api: createApi({ gh, repo: 'o/r', sleep: async () => {} }), sent };
}

test('GitHub の返事を判定用の状態にする', async () => {
  const s = await setup().api.snapshot(1);
  assert.deepEqual(s, { base: 'main', sameRepo: true, draft: false, labels: ['bug'], headSha: 'abc', behindBy: 0,
    build: 'success', aiReview: 'success', mainBuild: 'success', codex: null, unresolvedThreads: 1,
    threadsComplete: true, filesComplete: true, humanReasons: [] });
});
test('変更前の中身に記録の操作があれば本人確認', async () => {
  const s = await setup({ [`contents/${UI}?ref=base`]: 'dao.upsert(x)' }).api.snapshot(1);
  assert.equal(s.humanReasons.length, 1);
});
test('移動前の場所と中身も見る', async () => {
  const from = 'app/src/main/java/com/hinata/fitlog/data/A.kt';
  const s = await setup({ 'pulls/1/files': [{ filename: UI, previous_filename: from, status: 'renamed' }] }).api.snapshot(1);
  assert.match(s.humanReasons[0], /data\/A\.kt/);
});
test('中身を取れなければ本人確認', async () => {
  const s = await setup({ [`contents/${UI}?ref=abc`]: () => { throw new Error('HTTP 404'); } }).api.snapshot(1);
  assert.match(s.humanReasons[0], /読めない/);
});
test('ファイル数が合わなければ全部読めていない', async () => {
  const pull = { draft: false, changed_files: 2, labels: [], head: { sha: 'abc', repo: { full_name: 'o/r' } }, base: { ref: 'main' } };
  assert.equal((await setup({ 'pulls/1': pull }).api.snapshot(1)).filesComplete, false);
});
test('fork と、消えた fork を見分ける', async () => {
  for (const repo of [{ full_name: 'x/r' }, null]) {
    const pull = { draft: false, changed_files: 1, labels: [], head: { sha: 'abc', repo }, base: { ref: 'main' } };
    assert.equal((await setup({ 'pulls/1': pull }).api.snapshot(1)).sameRepo, false);
  }
});
test('指摘が次のページに続くなら全部読めていない', async () => {
  const graphql = { data: { repository: { pullRequest: { reviewThreads: { pageInfo: { hasNextPage: true }, nodes: [] } } } } };
  assert.equal((await setup({ graphql }).api.snapshot(1)).threadsComplete, false);
});
for (const [name, runs, want] of [
  ['なし', [], 'missing'],
  ['別のアプリの同名チェックは数えない', [run({ app: { slug: 'other' } })], 'missing'],
  ['実行中', [run({ status: 'in_progress', conclusion: null })], 'pending'],
  ['最新が失敗', [run(), run({ conclusion: 'failure', started_at: '2026-01-02T00:00:00Z' })], 'failure'],
  ['最新が成功', [run({ conclusion: 'failure' }), run({ started_at: '2026-01-02T00:00:00Z' })], 'success'],
]) test(`build の読み取り: ${name}`, async () => {
  assert.equal((await setup({ 'commits/abc/check-runs': { check_runs: runs } }).api.snapshot(1)).build, want);
});
for (const [state, want] of [['success', 'success'], ['pending', 'pending'], ['error', 'failure'], ['failure', 'failure']])
  test(`ai-review の読み取り: ${state}`, async () => {
    const s = await setup({ 'commits/abc/status': { statuses: [{ context: 'ai-review', state }] } }).api.snapshot(1);
    assert.equal(s.aiReview, want);
  });

for (const [name, list, want] of [['なし', [], 'missing'], ['実行中', [{ status: 'in_progress' }], 'pending'],
  ['失敗', [{ status: 'completed', conclusion: 'failure' }], 'failure']])
  test(`main のビルドは main の実行だけを見る: ${name}`, async () => {
    const key = 'actions/workflows/build-apk.yml/runs?branch=main&head_sha=m&per_page=1';
    assert.equal((await setup({ [key]: { workflow_runs: list } }).api.snapshot(1)).mainBuild, want);
  });

test('候補は ai-review が成功している PR だけ', async () => {
  const { api } = setup({ pulls: [{ number: 1, head: { sha: 'abc' } }, { number: 2, head: { sha: 'zzz' } }], 'commits/zzz/status': { statuses: [] } });
  assert.deepEqual(await api.listCandidates(), [1]);
});
test('マージには調べた SHA を渡す', async () => {
  const { api, sent } = setup({ 'pulls/1/merge': { sha: 'm' } });
  assert.equal(await api.merge(1, 'abc'), 'm');
  assert.deepEqual(sent, [['PUT', 'pulls/1/merge', { sha: 'abc', merge_method: 'merge' }]]);
});

const mine = (body) => ({ id: 7, user: { login: 'github-actions[bot]' }, body: `<!-- merge-gate -->\n${body}` });
test('コメントは初回だけ新規', async () => {
  const { api, sent } = setup(); await api.comment(1, 'a');
  assert.deepEqual(sent.map((x) => x.slice(0, 2)), [['POST', 'issues/1/comments']]);
});
test('内容が変われば前のコメントを更新', async () => {
  const { api, sent } = setup({ 'issues/1/comments': [mine('a')] }); await api.comment(1, 'b');
  assert.deepEqual(sent.map((x) => x.slice(0, 2)), [['PATCH', 'issues/comments/7']]);
});
test('同じ内容なら何もしない', async () => {
  const { api, sent } = setup({ 'issues/1/comments': [mine('a')] }); await api.comment(1, 'a');
  assert.deepEqual(sent, []);
});

// 順番に返し、最後の値は繰り返す
const seq = (...list) => { let i = 0; return () => list[Math.min(i++, list.length - 1)]; };
const RUNS = 'actions/workflows/build-apk.yml/runs';
const runsAt = (sha) => `${RUNS}?branch=main&head_sha=${sha}&per_page=1`;
const reply = (...list) => ({ workflow_runs: list });
const done = (conclusion) => reply({ status: 'completed', conclusion });

test('main のビルドを起動して結果を待つ', async () => {
  const { api, sent } = setup({ [runsAt('m')]: seq(reply(), reply({ status: 'in_progress' }), done('success')) });
  assert.equal(await api.buildMain(), 'success');
  assert.deepEqual(sent, [['POST', 'actions/workflows/build-apk.yml/dispatches', { ref: 'main' }]]);
});
for (const conclusion of ['failure', 'timed_out', 'cancelled'])
  test(`main が進んでいないのに ${conclusion} なら失敗`, async () => {
    assert.equal(await setup({ [runsAt('m')]: done(conclusion) }).api.buildMain(), 'failure');
  });
for (const [conclusion, want] of [['success', 'success'], ['failure', 'failure']])
  test(`新しいビルドに置き換わったら、その結果まで待つ: ${conclusion}`, async () => {
    const { api } = setup({ 'commits/main': seq({ sha: 'm' }, { sha: 'n' }),
      [runsAt('m')]: done('cancelled'), [runsAt('n')]: seq(reply({ status: 'in_progress' }), done(conclusion)) });
    assert.equal(await api.buildMain(), want);
  });
test('ビルドが終わらなければ失敗とみなす', async () => {
  assert.equal(await setup({ [runsAt('m')]: reply() }).api.buildMain(), 'failure');
});
