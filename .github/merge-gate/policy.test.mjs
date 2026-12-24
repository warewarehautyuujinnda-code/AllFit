import test from 'node:test';
import assert from 'node:assert/strict';
import { readdirSync, readFileSync } from 'node:fs';
import { fileURLToPath } from 'node:url';
import { AUTO_SOURCES, classifyFiles } from './policy.mjs';

const J = 'app/src/main/java/com/hinata/fitlog';
const T = 'app/src/test/java/com/hinata/fitlog';
const CHART = `${J}/ui/home/WeightChart.kt`;
const f = (filename, o = {}) => ({ filename, status: 'modified', before: '', after: '', ...o });
const auto = (...x) => assert.deepEqual(classifyFiles(x), []);
const human = (...x) => assert.notEqual(classifyFiles(x).length, 0);

test('確かめた表示用ファイル・画像・文書は自動', () => auto(
  f(CHART), f(`${J}/domain/Stats.kt`), f('app/src/main/res/drawable/icon.xml'),
  f('app/src/main/res/values/colors.xml'), f(`${T}/domain/StatsTest.kt`), f('docs/メモ.md')));

for (const p of [
  // 記録の値・日付・距離・削除対象を決めるもの
  'domain/GeoMath', 'domain/RunSessionAccumulator', 'domain/RecordDate', 'domain/NumberInput', 'domain/StrengthStats',
  'domain/StrengthPrefill', 'domain/BodyPart', 'domain/ExerciseCatalog', 'domain/Format', 'domain/WeeklyUi',
  'domain/GoogleHealthMerge', 'ui/common/DateUtil', 'ui/common/DatePickerField', 'ui/common/CurrentDateFlow',
  'ui/common/RecordDateState', 'ui/common/RecordCard', 'ui/strength/SetInputScreen', 'ui/strength/StrengthInputRequest',
  'ui/strength/StrengthCalendarScreen', 'ui/strength/ExercisePickerScreen', 'ui/strength/InsightViewModel',
  'ui/running/RunningManualEntryScreen', 'ui/running/RunningListScreen', 'ui/running/RunningDetailScreen',
  'ui/home/HomeScreen', 'ui/data/DataViewModel', 'data/AppDatabase', 'running/RunTracker', 'FitLogApp', 'MainActivity',
]) test(`本人確認: ${p}`, () => human(f(`${J}/${p}.kt`)));

for (const p of [
  'app/src/main/AndroidManifest.xml', 'app/src/main/res/xml/backup_rules.xml', `${T}/data/RecordRetentionRuleTest.kt`,
  `${T}/domain/StrengthStatsTest.kt`, 'AGENTS.md', 'CLAUDE.md', '.claude/skills/kaizen/SKILL.md',
  '.agents/skills/kaizen/SKILL.md', '.github/workflows/auto-merge.yml', 'app/build.gradle.kts',
  'gradle/libs.versions.toml', 'keystore/debug.keystore', '知らないファイル.txt',
  `${J}/ui/home/WeightChart.java`,
]) test(`本人確認: ${p}`, () => human(f(p)));

test('新しい画面のファイルは、確かめるまで本人確認', () =>
  human(f(`${J}/ui/home/NewCard.kt`, { status: 'added', before: null })));
test('新しいテストは自動', () => auto(f(`${T}/domain/NewTest.kt`, { status: 'added', before: null })));
test('data の新しいテストは本人確認', () => human(f(`${T}/data/NewTest.kt`, { status: 'added', before: null })));
test('対象外が1つでも混ざれば本人確認', () => human(f(CHART), f('AGENTS.md')));
test('変更なしの PR は本人確認', () => human());
test('表示用ファイルの削除は本人確認', () => human(f(CHART, { status: 'removed', after: null })));
test('テストの削除は本人確認', () => human(f(`${T}/domain/StatsTest.kt`, { status: 'removed', after: null })));
for (const to of [`${T}/domain/StatsTest.txt`, 'docs/StatsTest.kt', `${T}/domain/PlanProgressTest.kt`])
  test(`テストの移動は本人確認: ${to}`, () =>
    human(f(to, { status: 'renamed', previousFilename: `${T}/domain/StatsTest.kt` })));
test('data から表示用ファイルへの移動は本人確認', () =>
  human(f(CHART, { status: 'renamed', previousFilename: `${J}/data/A.kt` })));

for (const code of ['dao.upsert(\n  weight = 1.0\n)', 'mealDao?.deleteById(1)', 'db.strengthDao().deleteById(id)',
  'database.weightDao().upsert(x)', 'db.clearAllTables()', 'helper.writableDatabase.execSQL("DELETE FROM strength")',
  'repository.save(r, s)', 'repository::deleteRun', 'repository.apply { deleteRun(id) }', 'with(repository) { save(r) }',
  'WeightGoalStore(context).clear()', 'serverStore.saveSettings(u, t)', 'serverSync.sync(manual = true)',
  'app.refreshFromServer()', 'context.applicationContext as FitLogApp', 'context.deleteDatabase("x")',
  'context.getSharedPreferences("a", 0).edit { clear() }', 'context.openFileOutput("a", 0)', 'URL(u).openConnection()',
  'File(a).delete()', 'context.startActivity(i)', 'context.contentResolver',
  'import com.hinata.fitlog.data.FitLogBackup', 'com.hinata.fitlog.running.RunTracker.start()',
  'viewModel.save(d, w)', 'viewModel::save', 'viewModel.deleteRecords(ids)', 'viewModel.setGoal(1.0)',
  'viewModel.clearGoal()', 'viewModel.sendNow()', 'viewModel::refreshRecommendation',
  'onDelete = { }', 'onSave(date, dist)', 'onRecordExercise(x)',
]) {
  test(`変更後に記録の操作がある: ${code}`, () => human(f(CHART, { after: code })));
  test(`変更前に記録の操作がある: ${code}`, () => human(f(CHART, { before: code })));
}
test('表示に使う型の import は自動', () => auto(f(CHART, {
  after: 'import com.hinata.fitlog.data.entity.WeightEntity\nimport com.hinata.fitlog.data.GoogleHealthMeal\nonSelect(x)' })));
test('Kotlin の中身を読めなければ本人確認', () => human(f(CHART, { after: null })));

// 許可一覧と実際のコードがずれたら CI で気づけるようにする
const root = fileURLToPath(new URL('../../', import.meta.url));
const real = readdirSync(root + J, { recursive: true }).map((p) => p.replaceAll('\\', '/')).filter((p) => p.endsWith('.kt'));
test('実際のコードで自動になるのは、許可一覧のファイルだけ', () => {
  const passed = real.filter((p) => {
    const text = readFileSync(`${root}${J}/${p}`, 'utf8');
    return classifyFiles([f(`${J}/${p}`, { before: text, after: text })]).length === 0;
  });
  assert.deepEqual(passed.sort(), AUTO_SOURCES.map((p) => `${p}.kt`).sort());
});
