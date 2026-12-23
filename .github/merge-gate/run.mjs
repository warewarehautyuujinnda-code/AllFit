import { fileURLToPath } from 'node:url';
import { evaluate } from './evaluate.mjs';
import { createApi, createGh } from './github.mjs';

const list = (reasons) => reasons.map((r) => `- ${r}`).join('\n');
const short = (sha) => String(sha).slice(0, 7);

const text = {
  merge: (s) => `**自動マージの判定: 自動マージできる**（${short(s.headSha)}）\n\n試運転中のため、マージはしていない。`,
  merged: (s) => `**自動マージの判定: マージした**（${short(s.headSha)}）`,
  human: (s, reasons) => `**自動マージの判定: 本人確認待ち**（${short(s.headSha)}）\n\n`
    + `確認には合格した。次の理由で、マージは作者本人が行う。\n\n${list(reasons)}`,
  unknown: (e) => `**自動マージの判定: 判定できなかった**\n\nマージはしていない。もう一度判定が必要。\n\n- ${e.message}`,
  block: (s, reasons) => `**自動マージの判定: マージしない**（${short(s.headSha)}）\n\n${list(reasons)}`,
};

/** ai-review に合格した PR をすべて調べ、条件を満たすものを1件だけマージする。 */
export async function processPulls({ api, mode, log }) {
  const errors = [];
  let merged = null;
  let mergedSha = null;

  for (const number of await api.listCandidates()) {
    try {
      const s = await api.snapshot(number);
      let { decision, reasons } = evaluate(s);
      if (merged !== null) {
        decision = 'block';
        reasons = [`最新の main を取り込んでいない（#${merged} のマージで main が進んだ）`];
      }
      log(`#${number}: ${decision}\n${list(reasons)}`);
      if (decision !== 'merge' || mode !== 'on') {
        await api.comment(number, text[decision](s, reasons));
        continue;
      }
      try {
        mergedSha = await api.merge(number, s.headSha);
        merged = number;
      } catch (e) {
        await api.comment(number, text.block(s, [`GitHub がマージを受け付けなかった: ${e.message}`]));
        continue;
      }
      await api.comment(number, text.merged(s));
    } catch (e) {
      errors.push(`#${number}: ${e.message}`);
      if (merged !== number) await api.comment(number, text.unknown(e)).catch((c) => log(`#${number}: ${c.message}`));
    }
  }

  if (merged !== null) {
    const result = await api.buildMain(mergedSha).catch((e) => `確認できない: ${e.message}`);
    log(`main のビルド: ${result}`);
    if (result !== 'success' && result !== 'cancelled') {
      errors.push(`#${merged} のマージ後、main のビルドが成功していない（${result}）`);
      await api.openIssue(
        `main のビルドが失敗: #${merged} を自動マージした後`,
        `#${merged} を自動マージした後、main のビルドが成功しなかった（${result}）。\n\n`
        + 'main のビルドが成功するまで、自動マージは止まる。直す PR か取り消す PR を作り、作者本人が判断する。',
      );
    }
  }

  if (errors.length) throw new Error(errors.join('\n'));
  return { merged };
}

if (process.argv[1] === fileURLToPath(import.meta.url)) {
  const repo = process.env.GITHUB_REPOSITORY;
  const api = createApi({ gh: createGh(repo), repo });
  await processPulls({ api, mode: process.env.AUTO_MERGE_MODE, log: console.log });
}
