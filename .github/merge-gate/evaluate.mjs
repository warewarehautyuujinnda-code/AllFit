const CODEX_LOGIN = 'chatgpt-codex-connector[bot]';
const CODEX_STATE = /<!-- codex-review-state:v1 (.*?) -->/s;

/** Codex のまとめコメントから、レビューしたコミットと状態を読む。読めなければ null。 */
export function parseCodex(comments) {
  const last = comments.filter((c) => c.login === CODEX_LOGIN && CODEX_STATE.test(c.body)).at(-1);
  if (!last) return null;
  try {
    const review = JSON.parse(CODEX_STATE.exec(last.body)[1]).code_review;
    return review ? { sha: review.commit_sha, status: review.status } : null;
  } catch {
    return null;
  }
}

/** 集めた状態から、マージしてよいか（merge / human / block）を決める。 */
export function evaluate(s) {
  const blocked = [
    [s.base !== 'main', 'main 向けの PR ではない'],
    [!s.sameRepo, 'このリポジトリのブランチからの PR ではない'],
    [s.draft, '下書きの PR'],
    [s.labels.includes('hold'), '`hold` ラベルが付いている'],
    [s.behindBy !== 0, '最新の main を取り込んでいない（main が進んだ）'],
    [s.build !== 'success', `最新コミットのテスト・ビルドが成功していない（${s.build}）`],
    [s.aiReview !== 'success', `最新コミットが AI の確認に合格していない（${s.aiReview}）`],
    [s.mainBuild !== 'success', `main のビルドが成功していない（${s.mainBuild}）`],
    [s.codex?.sha !== s.headSha || s.codex?.status !== 'completed', '最新コミットの Codex レビューが完了していない'],
    [!s.threadsComplete, 'レビューの指摘をすべて読めなかった'],
    [s.unresolvedThreads !== 0, `未解決の指摘が ${s.unresolvedThreads} 件ある`],
    [!s.filesComplete, '変更ファイルをすべて読めなかった'],
  ].filter(([hit]) => hit).map(([, reason]) => reason);

  const human = [...s.humanReasons];
  if (s.labels.includes('needs-human')) human.push('`needs-human` ラベルが付いている');

  const decision = blocked.length ? 'block' : human.length ? 'human' : 'merge';
  return { decision, reasons: [...blocked, ...human] };
}
