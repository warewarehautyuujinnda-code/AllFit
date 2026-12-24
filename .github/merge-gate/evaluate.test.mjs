import test from 'node:test';
import assert from 'node:assert/strict';
import { evaluate, parseCodex } from './evaluate.mjs';

const ok = { base: 'main', sameRepo: true, draft: false, labels: [], headSha: 'abc', behindBy: 0,
  build: 'success', aiReview: 'success', mainBuild: 'success', codex: { sha: 'abc', status: 'completed' },
  unresolvedThreads: 0, threadsComplete: true, filesComplete: true, humanReasons: [] };
const d = (o) => evaluate({ ...ok, ...o }).decision;

test('全部そろえばマージ', () => assert.deepEqual(evaluate(ok), { decision: 'merge', reasons: [] }));

for (const [name, o] of Object.entries({
  'main 以外が対象': { base: 'dev' }, 'fork からの PR': { sameRepo: false }, '下書き': { draft: true },
  'hold 付き': { labels: ['hold'] }, 'main が進んだ': { behindBy: 1 },
  'テスト失敗': { build: 'failure' }, 'テスト中': { build: 'pending' }, 'テストなし': { build: 'missing' },
  'AI の確認なし': { aiReview: 'missing' }, 'AI の確認で不合格': { aiReview: 'failure' },
  'main のビルド失敗中': { mainBuild: 'failure' }, 'main のビルド中': { mainBuild: 'pending' },
  'Codex なし': { codex: null }, 'Codex が古いコミット': { codex: { sha: 'old', status: 'completed' } },
  'Codex が途中': { codex: { sha: 'abc', status: 'in_progress' } },
  '未解決の指摘': { unresolvedThreads: 1 }, '指摘を全部読めない': { threadsComplete: false },
  'ファイルを全部読めない': { filesComplete: false },
})) test(`止める: ${name}`, () => { assert.equal(d(o), 'block'); assert.ok(evaluate({ ...ok, ...o }).reasons.length); });

test('記録に関わるなら本人確認', () => assert.equal(d({ humanReasons: ['data/A.kt'] }), 'human'));
test('needs-human なら本人確認', () => assert.equal(d({ labels: ['needs-human'] }), 'human'));
test('不合格は本人確認より優先し、理由は両方出す', () => {
  const r = evaluate({ ...ok, build: 'failure', humanReasons: ['data/A.kt'] });
  assert.equal(r.decision, 'block'); assert.equal(r.reasons.length, 2);
});

const body = (j) => `<!-- codex-review-state:v1 ${j} -->`;
const good = body('{"code_review":{"commit_sha":"abc","status":"completed"}}');
const bot = 'chatgpt-codex-connector[bot]';
test('Codex の状態を読む', () => assert.deepEqual(parseCodex([{ login: bot, body: good }]), { sha: 'abc', status: 'completed' }));
test('Codex 以外が書いた印は信じない', () => assert.equal(parseCodex([{ login: 'someone', body: good }]), null));
test('壊れた印は無いものとして扱う', () => assert.equal(parseCodex([{ login: bot, body: body('{') }]), null));
