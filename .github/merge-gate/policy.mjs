// 自動マージしてよいファイルだけを挙げる。ここに無いものは、すべて本人が確認する。
const APP = 'app/src/main/java/com/hinata/fitlog/';
const TESTS = 'app/src/test/java/com/hinata/fitlog/';

/**
 * 表示だけを担い、保存する値・日付・削除する対象に影響しないことを確かめたファイル。
 * 画面のファイルでも、入力・日付・削除・記録画面への受け渡しに関わるものは入れない。
 * 足すときは、使われている先まで見て確かめ、作者本人の確認を受ける。
 */
export const AUTO_SOURCES = [
  'domain/PersonalInsights',
  'domain/PlanProgress',
  'domain/RunningStats',
  'domain/Stats',
  'domain/TrendPeriod',
  'domain/WeightAxis',
  'ui/common/GoogleHealthStatusLine',
  'ui/feedback/FeedbackAnnotateScreen',
  'ui/feedback/FeedbackButton',
  'ui/feedback/FeedbackCapture',
  'ui/home/WeightChart',
  'ui/running/GoogleHealthRunDetailScreen',
  'ui/running/RunningChart',
  'ui/running/RunningWeekCalendar',
  'ui/strength/ExerciseTrendScreen',
  'ui/strength/InsightScreen',
  'ui/strength/StrengthColors',
  'ui/theme/EspressoColors',
  'ui/theme/EspressoComponents',
  'ui/theme/Theme',
];

const AUTO_OTHERS = [
  /^app\/src\/main\/res\/(drawable|mipmap|values|font)[^/]*\//,
  /^docs\//,
];

// 許可したファイルに、記録や送信を扱うコードが入った（入っていた）場合に気づくための検査。
// `dao.upsert(` に続く行だけの変更も拾うため、差分ではなくファイル全体に当てる。
const DATA_ACCESS = [
  /\b\w*(Dao|Database|Repository|Store|ServerSync)\b/i,
  /\bdb\b/,
  /\bcom\.hinata\.fitlog\.data\.(?!entity\.|GoogleHealth(Meal|Exercise|Rules|StatusUi)\b)/,
  /\bcom\.hinata\.fitlog\.running\./,
  /\b(FitLogApp|FitLogBackup|SharedPreferences|refreshFromServer)\b/,
  /\b(execSQL|clearAllTables|getSharedPreferences|openFileOutput|FileOutputStream|openConnection|HttpURLConnection)\b/,
  /\b(deleteRecursively|openOrCreateDatabase|contentResolver|startActivity)\b/,
  /\.delete\w*\s*\(/,
  /\bviewModel\s*(\??\.|::)\s*(save|delete|update|add|hide|import|export|set|clear|send|refresh)/,
  /\bon(Save|Delete|Hide|Add|Update|Clear|Edit|Record)\w*/,
];

const autoSourceOf = (path) => AUTO_SOURCES.some((name) => path === `${APP}${name}.kt`);
const autoTestOf = (path, status) =>
  status === 'added'
    ? /^(domain|ui)\/.+Test\.kt$/.test(path.startsWith(TESTS) ? path.slice(TESTS.length) : '')
    : AUTO_SOURCES.some((name) => path === `${TESTS}${name}Test.kt`);

function reasonFor(file) {
  const { filename, previousFilename, status, before, after } = file;
  const outside = [filename, previousFilename].filter(Boolean).find((path) =>
    !autoSourceOf(path) && !autoTestOf(path, status) && !AUTO_OTHERS.some((re) => re.test(path)));
  if (outside) return `${outside}: 自動マージの対象外のファイル`;

  const code = [filename, previousFilename].some((path) => path?.startsWith('app/src/') && path.endsWith('.kt'));
  if (code && !['added', 'modified'].includes(status)) return `${filename}: コードかテストの削除・移動`;
  if (!autoSourceOf(filename)) return null;

  const contents = status === 'added' ? [after] : [before, after];
  if (contents.some((text) => typeof text !== 'string')) return `${filename}: 中身を読めない`;
  if (contents.some((text) => DATA_ACCESS.some((re) => re.test(text)))) {
    return `${filename}: 記録の保存・削除・送信などを扱うコードがある`;
  }
  return null;
}

/** 本人確認が必要な理由を返す。空なら自動マージの対象。 */
export function classifyFiles(files) {
  if (files.length === 0) return ['変更されたファイルがない'];
  return files.map(reasonFor).filter(Boolean);
}
