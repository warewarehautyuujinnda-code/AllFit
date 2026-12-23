import test from 'node:test';
import assert from 'node:assert/strict';
import { processPulls } from './run.mjs';

const ok = { base: 'main', sameRepo: true, draft: false, labels: [], headSha: 'abc', behindBy: 0,
  build: 'success', aiReview: 'success', mainBuild: 'success', codex: { sha: 'abc', status: 'completed' },
  unresolvedThreads: 0, threadsComplete: true, filesComplete: true, humanReasons: [] };

function fake({ pulls = { 1: ok }, build = 'success', ...over } = {}) {
  const calls = { comment: [], merge: [], buildMain: [], openIssue: [] };
  const rec = (name, result) => async (...args) => { calls[name].push(args); return result; };
  const api = {
    listCandidates: async () => Object.keys(pulls).map(Number),
    snapshot: async (n) => { if (pulls[n] instanceof Error) throw pulls[n]; return pulls[n]; },
    comment: rec('comment'), merge: rec('merge', 'merged-sha'),
    buildMain: rec('buildMain', build), openIssue: rec('openIssue'), ...over,
  };
  return { calls, run: (...mode) => processPulls({ api, mode: mode.length ? mode[0] : 'on', log: () => {} }) };
}

for (const mode of [undefined, '', 'dry-run', 'ON']) test(`試運転ではマージしない: ${mode}`, async () => {
  const f = fake();
  assert.deepEqual(await f.run(mode), { merged: null });
  assert.equal(f.calls.merge.length, 0);
  assert.equal(f.calls.comment.length, 1);
  assert.match(f.calls.comment[0][1], /自動マージできる/);
});

test('on なら調べた SHA でマージする', async () => {
  const f = fake();
  assert.deepEqual(await f.run(), { merged: 1 });
  assert.deepEqual(f.calls.merge, [[1, 'abc']]);
  assert.deepEqual(f.calls.buildMain, [['merged-sha']]);
  assert.equal(f.calls.openIssue.length, 0);
});

test('1回に1件だけマージし、残りには main が進んだと伝える', async () => {
  const f = fake({ pulls: { 1: ok, 2: ok } });
  await f.run();
  assert.equal(f.calls.merge.length, 1);
  assert.match(f.calls.comment.find(([n]) => n === 2)[1], /main が進んだ/);
});

test('本人確認の PR はマージしない', async () => {
  const f = fake({ pulls: { 1: { ...ok, humanReasons: ['data/A.kt: 対象外'] } } });
  assert.deepEqual(await f.run(), { merged: null });
  assert.equal(f.calls.merge.length, 0);
  assert.match(f.calls.comment[0][1], /本人確認待ち/);
  assert.match(f.calls.comment[0][1], /data\/A\.kt: 対象外/);
});

test('不合格の理由をコメントに出す', async () => {
  const f = fake({ pulls: { 1: { ...ok, build: 'failure', unresolvedThreads: 2 } } });
  await f.run();
  assert.equal(f.calls.merge.length, 0);
  assert.match(f.calls.comment[0][1], /成功していない/);
  assert.match(f.calls.comment[0][1], /未解決の指摘が 2 件/);
});

test('マージを拒否されたら次へ進む', async () => {
  const merged = [];
  const f = fake({ pulls: { 1: ok, 2: ok },
    merge: async (n) => { if (n === 1) throw new Error('Head branch was modified'); merged.push(n); return 's'; } });
  assert.deepEqual(await f.run(), { merged: 2 });
  assert.deepEqual(merged, [2]);
  assert.match(f.calls.comment.find(([n]) => n === 1)[1], /Head branch was modified/);
});

test('状態を読めない PR はマージせず、ほかを調べてから異常終了する', async () => {
  const f = fake({ pulls: { 1: new Error('HTTP 502'), 2: ok } });
  await assert.rejects(f.run(), /HTTP 502/);
  assert.deepEqual(f.calls.merge, [[2, 'abc']]);
  assert.equal(f.calls.buildMain.length, 1);
  assert.match(f.calls.comment.find(([n]) => n === 1)[1], /判定できなかった/);
});

test('main のビルド失敗で Issue を作り、異常終了する', async () => {
  const f = fake({ build: 'failure' });
  await assert.rejects(f.run(), /main/);
  assert.equal(f.calls.openIssue.length, 1);
});

test('main のビルドを確認できないときも Issue を作る', async () => {
  const f = fake({ buildMain: async () => { throw new Error('HTTP 500'); } });
  await assert.rejects(f.run(), /main/);
  assert.equal(f.calls.openIssue.length, 1);
});

test('新しいビルドに置き換わったときは失敗にしない', async () => {
  const f = fake({ build: 'cancelled' });
  assert.deepEqual(await f.run(), { merged: 1 });
  assert.equal(f.calls.openIssue.length, 0);
});
