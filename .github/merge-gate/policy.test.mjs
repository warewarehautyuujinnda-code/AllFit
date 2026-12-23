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
  'viewModel.save(date, weight)', 'viewModel.delete(item)', 'viewModel.deleteRecords(ids)', 'viewModel::save',
  'viewModel.updateExercise(a, b, c, d)', 'viewModel.addExercise(n, p)', 'viewModel.hideExercise(n, p)',
]) {
  test(`変更後に記録の操作がある: ${code}`, () => human(f(`${J}/ui/X.kt`, { after: code })));
  test(`変更前に記録の操作がある: ${code}`, () => human(f(`${J}/ui/X.kt`, { before: code })));
}
test('読むだけの observe は自動', () => auto(f(`${J}/ui/X.kt`, { after: 'repository.observeAll()' })));
test('Kotlin の中身を読めなければ本人確認', () => human(f(`${J}/ui/X.kt`, { after: null })));
