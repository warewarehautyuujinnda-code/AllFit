// 自動マージしてよいファイルだけを挙げる。ここに無いものは、すべて本人が確認する。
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

// 記録の追加・更新・削除・書き出し・読み込み・送信。
// `dao.upsert(` に続く行だけの変更も拾うため、差分ではなくファイル全体に当てる。
const DATA_CALLS = [
  /\b(dao|\w+Dao|repository|\w+Repository)\s*\??\.\s*(?!observe)\w+\s*\(/,
  /\b(ServerSync|ServerSyncStore|FitLogBackup|SharedPreferences|RunTrackingController)\b/,
  /\b(serverSync|serverStore|serverSyncStore)\b/, // 変数経由の送信・送信先の変更
  // 画面から ViewModel 経由で記録を書く呼び出し
  /\bviewModel\s*(\??\.|::)\s*(save|delete|update|add|hide|import|export)/,
  /\b(refreshFromServer|deleteDatabase|openOrCreateDatabase|deleteRecursively|HttpURLConnection)\b/,
];

const isAutoPath = (path) =>
  AUTO_PATHS.some((re) => re.test(path)) && !HUMAN_PATHS.some((re) => re.test(path));

const isAppKotlin = (path) => path.startsWith('app/src/main/') && path.endsWith('.kt');

function reasonFor(file) {
  const paths = [file.filename, file.previousFilename].filter(Boolean);
  const outside = paths.find((path) => !isAutoPath(path));
  if (outside) return `${outside}: 自動マージの対象外のファイル`;
  if (file.status === 'removed' && file.filename.startsWith('app/src/test/')) {
    return `${file.filename}: テストの削除`;
  }
  if (!paths.some(isAppKotlin)) return null;

  const contents = [];
  if (file.status !== 'added') contents.push(file.before);
  if (file.status !== 'removed') contents.push(file.after);
  if (contents.some((text) => typeof text !== 'string')) {
    return `${file.filename}: 中身を読めない`;
  }
  if (contents.some((text) => DATA_CALLS.some((re) => re.test(text)))) {
    return `${file.filename}: 記録の保存・削除・送信などを扱うファイル`;
  }
  return null;
}

/** 本人確認が必要な理由を返す。空なら自動マージの対象。 */
export function classifyFiles(files) {
  if (files.length === 0) return ['変更されたファイルがない'];
  return files.map(reasonFor).filter(Boolean);
}
