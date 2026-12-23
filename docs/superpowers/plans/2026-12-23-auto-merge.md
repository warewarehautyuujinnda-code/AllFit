# PR の自動マージ Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** 確認にすべて合格した PR だけを自動でマージし、記録データに関わる PR は本人のマージ待ちにする。

**Architecture:** AI がスキル `merge-check` で中身を確認し、合格したコミットに commit status `ai-review` を付ける。それをきっかけに `main` 側の `auto-merge.yml` が動き、Node のスクリプトが条件をすべて調べ直してマージする。判定（純粋な関数）と GitHub とのやりとりは分ける。

**Tech Stack:** GitHub Actions、Node.js 標準機能のみ（`node --test`、追加パッケージなし）、`gh` CLI、GitHub ruleset

**Spec:** `docs/superpowers/specs/2026-12-23-auto-merge-design.md`

## Global Constraints

- 自動マージは、許可一覧にあるファイルだけを変える PR に限る。迷うものは本人確認に回す。
- PR 側のコードを `auto-merge.yml` で checkout・実行しない。
- `main` へ直接 push しない。この仕組みを入れる PR も本人がマージする。
- `AUTO_MERGE_MODE` が `on` のときだけマージする。未設定やほかの値は試運転（判定だけ）。
- `main` の保護と `AUTO_MERGE_MODE=on` は、それぞれ直前に本人の了承を取る。
- PR に出す文は日本語。マージ方法は今までと同じ merge commit。
- 作業は最新の `origin/main` から切った `issue-<番号>-auto-merge` で、別の worktree（`C:\Git\AllFit-wt\`）を使って行う。

## 実装で変えたこと（2026-12-23）

全体レビューで見つかった穴を直したため、下の Task 1〜3 のコード例とは次の点が違う。正は実装と設計書。

- 対象の判定は、危ない書き方を除く方式から、確かめたファイルだけを許す方式（`AUTO_SOURCES`）に変えた。
- テストの移動も本人確認にした。
- `main` のビルド結果は、`main` で動いた実行だけから読む。GitHub の返事を読む部分は `github.mjs` に分けた。
- 判定できなかったときも PR にコメントする。`merge-check` の待ち時間に上限（40分）を付けた。

## Review Focus

1. `data/` のファイルを `ui/` へ移動した PR → 移動前の場所も見て本人確認にする（Task 1）
2. 保存する値だけを変え、呼び出しの行は変えていない PR → 本人確認にする（Task 1）
3. Codex のコメントがない、形が変わった、古いコミットのもの → マージしない（Task 2）
4. 指摘が100件を超えて全部読めない → 未解決があるものとして止める（Task 2）
5. 判定した直後にコミットが増えた → 調べた SHA を指定してマージし、GitHub に拒否させる（Task 3）

## File Structure

| ファイル | 役割 |
|---|---|
| `.github/merge-gate/policy.mjs` | 変更ファイルが自動マージの対象かを決める |
| `.github/merge-gate/evaluate.mjs` | 集めた状態から merge / human / block を決める |
| `.github/merge-gate/run.mjs` | GitHub から状態を集め、コメント・マージ・ビルド確認を行う |
| `.github/merge-gate/*.test.mjs` | 上の3つのテスト |
| `.github/workflows/auto-merge.yml` | `run.mjs` を動かす |
| `.github/workflows/build-apk.yml` | 判定のテストを CI に足す |
| `.claude/skills/merge-check/SKILL.md` | AI の確認手順 |
| `AGENTS.md`、`.claude/skills/kaizen/SKILL.md` | マージのルールを変更 |

---

### Task 1: 変更ファイルの判定

**Files:** Create `.github/merge-gate/policy.mjs`、Test `.github/merge-gate/policy.test.mjs`、Modify `.github/workflows/build-apk.yml`

**Interfaces — Produces:**
- `ChangedFile = { filename, previousFilename?: string, status: 'added'|'modified'|'removed'|'renamed', before: string|null, after: string|null }`
- `classifyFiles(files: ChangedFile[]): string[]` — 本人確認が必要な理由。空なら自動マージの対象。

- [ ] **Step 1: 失敗するテストを書く**

```js
import test from 'node:test';
import assert from 'node:assert/strict';
import { classifyFiles } from './policy.mjs';

const J = 'app/src/main/java/com/hinata/fitlog';
const T = 'app/src/test/java/com/hinata/fitlog';
const f = (filename, o = {}) => ({ filename, status: 'modified', before: '', after: '', ...o });
const auto = (...x) => assert.deepEqual(classifyFiles(x), []);
const human = (...x) => assert.notEqual(classifyFiles(x).length, 0);

test('画面・計算・画像・文書は自動', () => auto(
  f(`${J}/ui/home/HomeScreen.kt`), f(`${J}/domain/Stats.kt`),
  f('app/src/main/res/drawable/icon.xml'), f('app/src/main/res/values/colors.xml'),
  f(`${T}/domain/StatsTest.kt`), f('docs/メモ.md')));

for (const p of [
  `${J}/data/AppDatabase.kt`, `${J}/running/RunTracker.kt`, `${J}/FitLogApp.kt`, `${J}/MainActivity.kt`,
  'app/src/main/AndroidManifest.xml', 'app/src/main/res/xml/backup_rules.xml',
  `${T}/data/RecordRetentionRuleTest.kt`, 'AGENTS.md', 'CLAUDE.md', '.claude/skills/kaizen/SKILL.md',
  '.agents/skills/kaizen/SKILL.md', '.github/workflows/auto-merge.yml', 'app/build.gradle.kts',
  `${J}/domain/RunSessionAccumulator.kt`, `${J}/domain/RecordDate.kt`, `${J}/domain/NumberInput.kt`,
  `${J}/ui/common/RecordDateState.kt`, 'gradle/libs.versions.toml', 'keystore/debug.keystore', '知らないファイル.txt',
]) test(`本人確認: ${p}`, () => human(f(p)));

test('対象外が1つでも混ざれば本人確認', () => human(f(`${J}/domain/Stats.kt`), f('AGENTS.md')));
test('変更なしの PR は本人確認', () => human());
test('テストの削除は本人確認', () => human(f(`${T}/domain/StatsTest.kt`, { status: 'removed', after: null })));
test('data から ui への移動は本人確認', () => human(f(`${J}/ui/A.kt`,
  { status: 'renamed', previousFilename: `${J}/data/A.kt` })));

for (const code of ['dao.upsert(\n  weight = 1.0\n)', 'dao.deleteById(item.id)', 'repository.save(r, s)',
  'repository.import(text)', 'repository.exportToJson()', 'repository.addExercise(n, p)',
  'mealDao?.deleteById(1)', 'app.refreshFromServer()', 'ServerSync(context)', 'serverStore.saveSettings(url, token)', 'serverSync.sync(manual = true)', 'context.deleteDatabase("x")',
]) {
  test(`変更後に記録の操作がある: ${code}`, () => human(f(`${J}/ui/X.kt`, { after: code })));
  test(`変更前に記録の操作がある: ${code}`, () => human(f(`${J}/ui/X.kt`, { before: code })));
}
test('読むだけの observe は自動', () => auto(f(`${J}/ui/X.kt`, { after: 'repository.observeAll()' })));
test('Kotlin の中身を読めなければ本人確認', () => human(f(`${J}/ui/X.kt`, { after: null })));
```

- [ ] **Step 2: 失敗を確認** — Run: `node --test .github/merge-gate/policy.test.mjs` / Expected: FAIL（`policy.mjs` がない）

- [ ] **Step 3: `classifyFiles` を実装**

許可するパスは次だけ。`filename` と `previousFilename` の両方に当てる。

```js
const AUTO_PATHS = [
  /^app\/src\/main\/java\/com\/hinata\/fitlog\/(ui|domain)\//,
  /^app\/src\/main\/res\/(drawable|mipmap|values|font)[^/]*\//,
  /^app\/src\/test\/java\/com\/hinata\/fitlog\/(ui|domain)\//,
  /^docs\//,
];
// 許可パスの中でも、保存される値そのものを作るもの
const HUMAN_PATHS = [
  /\/(domain|ui\/common)\/(RunSessionAccumulator|RecordDate|RecordDateState|NumberInput)(Test)?\.kt$/,
];
const DATA_CALLS = [
  /\b(dao|\w+Dao|repository|\w+Repository)\s*\??\.\s*(?!observe)\w+\s*\(/,
  /\b(ServerSync|ServerSyncStore|FitLogBackup|SharedPreferences|RunTrackingController)\b/,
  /\b(serverSync|serverStore|serverSyncStore)\b/, // 変数経由の送信・送信先の変更
  /\b(refreshFromServer|deleteDatabase|openOrCreateDatabase|deleteRecursively|HttpURLConnection)\b/,
];
```

`DATA_CALLS` は `app/src/main/` の `.kt` の `before` と `after` に当てる。追加なら `before`、削除なら `after` の `null` は正常。それ以外の `null` は本人確認。理由にはファイル名を入れる。

- [ ] **Step 4: 合格を確認** — Run: `node --test .github/merge-gate/policy.test.mjs` / Expected: 全件 PASS

- [ ] **Step 5: 実際のコードで確かめる** — `origin/main` の `ui/**/*.kt` を1件ずつ `classifyFiles` に渡す。Expected: `DataViewModel.kt`、`MealViewModel.kt`、`RunningViewModel.kt`、`StrengthViewModel.kt`、`WeightViewModel.kt`、`SettingsViewModel.kt` が必ず本人確認になる。自動になったファイルに記録の書き込みがあれば、その呼び方をテストに足して直す。

- [ ] **Step 6: CI に足す** — `build-apk.yml` の checkout の直後に、`Run merge gate tests` として `node --test .github/merge-gate/*.test.mjs` を追加する。ジョブ名 `build` は変えない。

- [ ] **Step 7: Commit** — `feat: 自動マージの対象ファイルを判定する`

### Task 2: マージの判定

**Files:** Create `.github/merge-gate/evaluate.mjs`、Test `.github/merge-gate/evaluate.test.mjs`

**Interfaces:**
- Consumes: `classifyFiles` の戻り値を `humanReasons` として受け取る
- Produces:
  - `parseCodex(comments: {login, body}[]): { sha, status } | null`
  - `evaluate(s: Snapshot): { decision: 'merge'|'human'|'block', reasons: string[] }`
  - `Snapshot = { base, sameRepo, draft, labels: string[], headSha, behindBy: number, build, aiReview, mainBuild, codex, unresolvedThreads: number, threadsComplete: boolean, filesComplete: boolean, humanReasons: string[] }`
  - `build`、`aiReview`、`mainBuild` は `'success'|'failure'|'pending'|'missing'`

- [ ] **Step 1: 失敗するテストを書く**

```js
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
```

- [ ] **Step 2: 失敗を確認** — Run: `node --test .github/merge-gate/evaluate.test.mjs` / Expected: FAIL
- [ ] **Step 3: 2つの関数を実装** — 理由は1条件につき日本語1文。`has_unresolved_findings` は解決後に変わるか確かめていないので使わず、`unresolvedThreads` で判断する。印が複数あれば最後のものを使う。
- [ ] **Step 4: 合格を確認** — Run: `node --test .github/merge-gate/evaluate.test.mjs` / Expected: 全件 PASS
- [ ] **Step 5: Commit** — `feat: マージしてよいかを判定する`

### Task 3: GitHub とのやりとり

**Files:** Create `.github/merge-gate/run.mjs`、`.github/workflows/auto-merge.yml`、Test `.github/merge-gate/run.test.mjs`

**Interfaces:**
- Consumes: `classifyFiles`、`parseCodex`、`evaluate`
- Produces: `processPulls({ api, mode, log }): Promise<{ merged: number|null }>`
- `api` は次を持つ。テストでは偽物を渡し、本番は `gh api` で作る。
  - `listCandidates(): Promise<number[]>` — `main` 向けの開いた PR のうち、先頭コミットの `ai-review` が success のもの
  - `snapshot(number): Promise<Snapshot>`
  - `comment(number, body): Promise<void>` — `<!-- merge-gate -->` 付きの1件を更新。同じ内容なら何もしない
  - `merge(number, sha): Promise<string>` — マージ後の SHA
  - `buildMain(sha): Promise<'success'|'failure'>`
  - `openIssue(title, body): Promise<void>`

- [ ] **Step 1: 失敗するテストを書く** — 偽の `api` に呼び出しを記録させ、次を確かめる。

| テスト名 | 確かめること |
|---|---|
| `試運転ではマージしない` | `mode` が `undefined`、`'dry-run'`、`'ON'` のとき `merge` が0回、`comment` が1回 |
| `on なら調べた SHA でマージする` | `merge(1, 'abc')` が1回、続けて `buildMain` が1回 |
| `1回に1件だけマージする` | 候補2件とも合格でも `merge` は1回 |
| `本人確認の PR はマージしない` | `merge` が0回、コメントに「本人確認待ち」 |
| `不合格の理由をコメントに出す` | `reasons` の全文がコメントにある |
| `マージを拒否されたら次へ進む` | `merge` が例外 → その PR に理由をコメントし、次の候補を調べる |
| `状態を読めない PR はマージしない` | `snapshot` が例外 → `merge` 0回、処理は続き、最後に異常終了する |
| `main のビルド失敗で Issue を作る` | `buildMain` が `'failure'` → `openIssue` が1回、異常終了する |

- [ ] **Step 2: 失敗を確認** — Run: `node --test .github/merge-gate/run.test.mjs` / Expected: FAIL

- [ ] **Step 3: `processPulls` と本番用の `api` を実装**

  - ファイル: `pulls/N/files` を全ページ読み、件数が PR の `changed_files` と違えば `filesComplete: false`。中身は `contents` を PR の base と head の SHA で読む。
  - `behindBy`: `compare/main...<head>` の `behind_by`
  - `build`、`mainBuild`: 該当 SHA の GitHub Actions の check-run `build` のうち最新のもの
  - 指摘: GraphQL `reviewThreads(first:100)`。`hasNextPage` なら `threadsComplete: false`
  - マージ: `PUT pulls/N/merge` に `sha` と `merge_method=merge` を渡す
  - `buildMain`: `build-apk.yml` を `main` で起動し、`head_sha` がマージ後の SHA と同じ実行を探して、20分まで待つ。時間切れは `'failure'`

- [ ] **Step 4: `auto-merge.yml` を作る**

```yaml
name: Auto merge
on:
  status:
  workflow_dispatch:
permissions:
  contents: write
  pull-requests: write
  issues: write
  actions: write
  checks: read
  statuses: read
# 待機中の実行が置き換わっても、毎回すべての候補を調べるので取りこぼさない
concurrency:
  group: auto-merge
  cancel-in-progress: false
jobs:
  gate:
    if: github.event_name == 'workflow_dispatch' || (github.event.context == 'ai-review' && github.event.state == 'success')
    runs-on: ubuntu-latest
    timeout-minutes: 30
    steps:
      - uses: actions/checkout@v4
        with:
          ref: main
          persist-credentials: false
      - run: node .github/merge-gate/run.mjs
        env:
          GH_TOKEN: ${{ github.token }}
          AUTO_MERGE_MODE: ${{ vars.AUTO_MERGE_MODE }}
```

- [ ] **Step 5: 全テストの合格を確認** — Run: `node --test .github/merge-gate/*.test.mjs` / Expected: 全件 PASS
- [ ] **Step 6: Commit** — `feat: 条件を満たした PR を自動でマージする（初期状態は試運転）`

### Task 4: AI の確認手順とルール

**Files:** Create `.claude/skills/merge-check/SKILL.md`、Modify `AGENTS.md`、`.claude/skills/kaizen/SKILL.md`

- [ ] **Step 1: `merge-check` を書く** — 引数は PR 番号。設計書の「1. AI が行う確認」の5項目を、順番と数字（Codex 30分、直しは3回まで）を変えずに手順にする。加えて次を書く。
  - 別の AI に渡すのは Issue 本文、`git diff origin/main...HEAD`、`AGENTS.md` だけ。実装の説明は渡さない。返事は、設計書の5つの観点ごとに「合格 / 不合格 / 判断できない」と根拠の `ファイル:行`。
  - 「判断できない」は合格にしない。記録に影響するなら `needs-human` を付ける。
  - 印を付ける直前に先頭の SHA を取り直し、確認した SHA と同じときだけ付ける。

```bash
gh api "repos/{owner}/{repo}/statuses/$SHA" -f state=success -f context=ai-review \
  -f description="確認に合格" -f target_url="$COMMENT_URL"
```

  - 印を付けたら結果のコメントを待つ。「main が進んだ」で止まったら最初からやり直す（3回には数えない）。
  - `gh pr merge` とマージ用の API を自分で呼ばない。

- [ ] **Step 2: ルールを変える** — `AGENTS.md` の「PR をマージしない」の項目を次に置き換える。

> **main に直接コミット・push しない。AI は自分で PR をマージしない。** マージは、確認にすべて合格した PR を `auto-merge.yml` が行うか、作者本人が行う。記録データに関わる PR は必ず本人がマージする（main に入ったものは、そのまま本人のスマホで動く実運用のアプリになるため）。PR を作ったら `.claude/skills/merge-check/SKILL.md` の手順で確認する。

  `kaizen` は、マージを人間だけに限っている3か所（「なぜこの形なのか」「手順4」「守ること」）を同じ内容にし、手順5「`merge-check` で確認する」を足す。冒頭の「4ステップ」は「5ステップ」にする。

- [ ] **Step 3: 食い違いがないか確認** — Run: `grep -rnE 'マージ' AGENTS.md .claude/skills` / Expected: 「必ず人間がマージする」という古い決まりが残っていない
- [ ] **Step 4: Commit** — `docs: 自動マージの確認手順とルールを追加する`

### Task 5: 試運転

- [ ] **Step 1:** ラベル `hold` と `needs-human` を作る。PR を作り、CI と Codex を確認する。**本人がマージする。**
- [ ] **Step 2:** 実際の PR 3件で `merge-check` を行う。少なくとも1件は `data/` を変えるものにする。
- [ ] **Step 3:** 次も実物で確かめる: `hold` 付き、確認後にコミットを追加、古い `main` のまま。Expected: どれも「自動マージできる」にならない。
- [ ] **Step 4:** 判定の一覧を本人に見せる。1件でも間違いがあれば、テストを足して直し、3件を数え直す。

### Task 6: 有効にする

- [ ] **Step 1: 本人の了承を取り、`main` の保護を有効にする** — ruleset `main-protection`、対象 `refs/heads/main`、`enforcement: active`、`bypass_actors: []`。

| rule | 値 |
|---|---|
| `deletion`、`non_fast_forward` | 有効 |
| `pull_request` | 承認数 0、`required_review_thread_resolution: true` |
| `required_status_checks` | `build`（integration_id 15368）と `ai-review`、`strict_required_status_checks_policy: true` |

  Expected: `gh api repos/{owner}/{repo}/rules/branches/main` に4つの rule が出る。困ったときは本人が GitHub の設定画面から ruleset を無効にすれば戻せる。

- [ ] **Step 2: 別に本人の了承を取り、`gh variable set AUTO_MERGE_MODE --body on` を実行する**
- [ ] **Step 3: 対象内の PR 1件で最後まで見届ける** — Expected: マージ、`main` の `build` 成功、`latest` リリースの APK 更新まで終わる
- [ ] **Step 4: 止め方を本人に伝える** — 1件だけなら `hold`、全部なら `gh variable set AUTO_MERGE_MODE --body dry-run`
