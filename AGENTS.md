# FitLog の開発ルール（AI エージェント共通）

このファイルが開発ルールの本体です。Claude Code・Codex・Antigravity（Gemini）など、どの AI ツールで作業するときもこのルールに従ってください。
（Claude Code は `CLAUDE.md` から、このファイルを読み込みます）

このアプリは作者本人が毎日使っている記録アプリで、入っているのは実データ（体重・食事・トレーニング）。
やり直しのきかない変更を入れないことを最優先にする。

## 絶対ルール: 利用者のデータを消さない

### 種目（exercise）の削除は「一覧から隠す」だけ

- 種目選択画面の削除は **論理削除**。`exercise.hiddenAt` に日時を入れて一覧に出さなくするだけで、
  種目の定義・説明・その種目の記録（`strength` / `strength_set`）・メモは DB にそのまま残す。
- そのため `ExerciseDao` には削除のクエリを置かない（`@Delete`、`DELETE FROM exercise`、
  行の削除を伴う `OnConflictStrategy.REPLACE` も使わない）。
  `ExerciseRetentionRuleTest` がソースを走査してこの決まりを検査している。
- 同じ名前で種目を追加し直すと、説明も記録もそのままに一覧へ戻る（`hiddenAt` を戻すだけ）。

### 記録をまとめて消す機能を置かない

- 「すべての記録を削除」（旧 FR-13 全データ削除）は 2026年12月に廃止した（Issue #116）。
  誤操作ひとつで毎日の実データを全部失う入り口を、画面にもコードにも置かない。
- 記録の削除は、各タブで1件ずつ（FR-05）だけ。
- DAO に条件なしの `DELETE FROM <テーブル>`（`deleteAll` のたぐい）を置かない。
  `RecordRetentionRuleTest` がソースを走査してこの決まりを検査している。

### そのほか

- Room のマイグレーションで破壊的フォールバック（`fallbackToDestructiveMigration`）を使わない。
  列・テーブルの追加と、データを引き継ぐ作り直しだけで上げる。
- 読み込み（FR-12）は全置換ではなくマージ。既にある記録や、利用者が書いた説明を
  古いバックアップで上書きして失わせない（`mergeImportedExercise` 参照）。

## データ設計の方針: AI に渡して読めること

書き出した JSON（FR-11）はそのまま AI に渡して分析させる前提。構造の説明が要らない形を保つ。

- **種目（`exercise`）= オブジェクト**。「その種目がどういうものか」を持つ。
  説明（`description`）はプロパティのひとつで、今後プロパティを増やすときもこのテーブルに足す。
- **記録（`strength` + `strength_set`）= 出来事**。「いつ・何を・どれだけやったか」。
  種目とは種目名（`strength.ex` = `exercise.name`）で紐づく。
- **メモ（`strength.memo`）= その回の主観**。感覚・感想・フォームで意識したこと。
  種目の説明（種目とは何か）と対になる情報として積み上げる。
- 新しくテーブルを足したら、書き出し（`FitLogBackup`）と読み込みにも必ず通す。
  片方だけに存在するデータを作らない。

## 自宅サーバー（ラズパイ）への送信

2026年12月から、体重・筋トレの記録の「写し」を自宅のラズパイ（FitLog サーバー）へ送っている（`ServerSync`）。
ラズパイ側は Google Health の睡眠・心拍などと合わせて、翌日のメニューの判定に使う。

- 送るのは写し。端末の記録が正であり、送れなくてもアプリの動作は変わらない。
- 毎回すべての記録（体重・筋トレ・セット・種目）を `FitLogBackup` の形で送り、ラズパイ側が丸ごと入れ替える。
  そのため「未送信」の印を Room に持たない（テーブルもマイグレーションも増やさない）。
  `FitLogBackup` の項目を変えたら、ラズパイ側（`fitlog-server/server.py` の `to_rows`）も合わせる。
- 送り先と合言葉は SharedPreferences（`ServerSyncStore`）に置き、書き出しJSONには入れない。
- ホームの「今日のおすすめ」（FR-15）は、ラズパイの `GET /api/judgment`（合言葉は送信と同じ `X-FitLog-Token`）から取る。
  アプリを開いたときに「送る → 取る」の順で動く（今日の記録まで入った判定にするため）。
  判定の中身はラズパイの `judge.py` / `judge_config.py` で決まり、アプリは出すだけ。数字の調整はラズパイ側で行う。
  部位・時間・調子の選び直し（FR-18）も同じ分担にする。重さ・回数・注意書きは、ラズパイが部位 × 調子の全部を
  `strength.options` で返し（v12 から）、アプリは選んで時間に合わせるだけ（`domain/TodayMenu.kt`）。ジムではラズパイに
  つながらないため、選ぶたびに聞きに行く作りにしない。セット数を変えたら、目標の回数・記録画面に入れる行・注意書き・
  ランの案内も必ず合わせる。短くした日を次の手本にしない決まりは `judge.py` の `template_day_of` にある。
  最後に取れた判定は `ServerSyncStore` に保存して家の外でも出す。ラズパイの判定の写しで記録ではないので、書き出しJSONには入れない。
  返事の形を変えたら、ラズパイ側の `schema_version` と `JudgmentRules.SUPPORTED_SCHEMA` を合わせて上げる。
- Google Health の食事（カロリー・PFC）と運動（ラン）は、ラズパイが Google Health API で取り込んでいる。
  FitLog はラズパイの `GET /api/google-health`（合言葉は同じ `X-FitLog-Token`、fitlog-server v9 から）でその写しを受け取り、
  ホームの摂取カロリー・食事タブ・ランニングタブ・今週のラン目標に出す（Issue #117）。
  - アプリを開いたときと「更新」で「送る → Google Health の写しを取る → 今日のおすすめを取る」の順で動く（`FitLogApp.refreshFromServer`）。
    取るときは `refresh=1` を付け、ラズパイにその場で直近の分を Google Health から取り直してもらう（cron の3時間おきを待たない）。
  - 写しは `GoogleHealthStore`（ファイル）に保存して家の外でも出す。正は Google Health なので Room には載せず、
    書き出しJSONにも入れない。FitLog からは消せない（Google Health で消すと、次の更新で消える）。
  - 食事は手入力と Google Health を足す。ランは Fitbit Air が FitLog の GPS 計測と同じランも記録するので、
    同じ日で時間が重なるか距離がほぼ同じものは1回として数える（`runHistoryOf`）。
  - 返事の形を変えたら、ラズパイ側の `schema_version` と `GoogleHealthRules.SUPPORTED_SCHEMA` を合わせて上げる。
- ラズパイはインターネットに公開しない。暗号化なしの http を許可するのは
  `res/xml/network_security_config.xml` に書いたラズパイの IP アドレスだけ。
- 合言葉（`X-FitLog-Token`）を付けて話しかける前に、毎回「相手が本当に自宅のラズパイか」を答え合わせする（Issue #122）。
  アプリが乱数を `GET /api/hello?nonce=…`（合言葉なし、fitlog-server v11 から）で送り、ラズパイが合言葉を鍵にした
  HMAC-SHA256 を返し、アプリが合ったときだけ本番の通信をする（`ServerSync.confirmHome`・`ServerSyncRules.checkHello`）。
  自動でも手動（「今すぐ送る」「更新」）でも同じで、確かめられなければ送らず一言出すだけ。
  ラズパイに新しい口を足すときも、合言葉が要るものは必ずこの答え合わせのあとに呼ぶ。
  前置き（`HELLO_PREFIX`）を変えるときは、ラズパイ側の `server.py` と合わせる。
- 合言葉の入った `fitlog_server_sync`（SharedPreferences）はスマホのバックアップから外している
  （`res/xml/data_extraction_rules.xml`・`res/xml/backup_rules.xml`、`BackupRulesTest` が検査）。
  合言葉を別の保存先に移すときは、そこもバックアップから外す。

## じぶん研究所（FR-17）

論文で言われていることが本人にも当てはまるかを、端末の記録だけで確かめる（`domain/PersonalInsights.kt`）。

- 結論を急がない。片方の組が8回未満なら結論も平均も出さず、偶然で説明できる差は「差は見えない」と出す。
  条件を足すと偶然の当たりが増えるので、Holm 法の補正に必ず含める。
- 論文の説明（`InsightFactor.claim`）は、出典を実際に開いて確かめたものだけを書く。
- 「今日のおすすめ」（ラズパイの判定）は変えない。研究所の結果は、その隣に添える参考情報。
- 結果は毎回計算する。記録ではないので、Room にも書き出しJSONにも入れない。

## 画面まわり

- 表示文言は日本語。文字列は各 Composable に直接書く（`strings.xml` は使っていない）。
- 種目の一覧は「記録していない種目は出さない」方針（Issue #47）。
  ただし説明を書いて追加した種目は、まだ記録が無くても部位タブに出す。

## 作業の進め方（どのツールでも同じ）

- 改善は **Issue → ブランチ → プルリクエスト** の順で進める。
  - Issue に「何が問題か / どうなってほしいか」を書く。
  - ブランチは最新の main から切る。名前は `issue-<番号>-<短い英語>`（例: `issue-4-running-record`）。
  - PR には `Closes #<番号>` と、何を変えたか、何を確認できたか（できなかったことも）を書く。
- **main に直接コミット・push しない。PR をマージしない。** マージは必ず作者本人が判断する
  （main に入ったものは、そのまま本人のスマホで動く実運用のアプリになるため）。
- 1つの Issue・ブランチ・PR に、関係のない改善を混ぜない。
- ビルドやテストが手元で動かせない環境なら、その旨を PR に書いて先に進めてよい。
  CI（`.github/workflows/build-apk.yml`）が単体テストと APK のビルドを行う。
- ほかの AI ツールが同じ画面を触っている途中のブランチがあれば、同じファイルを同時に変えない（変更がぶつかるため）。

## 見た目（デザイン）を変える作業

- 見た目の変更は `app/src/main/java/com/hinata/fitlog/ui/`（とくに色・文字・形をまとめた `ui/theme/`）と
  `app/src/main/res/`（アイコン・画像）の中で行う。
- その作業では、データまわり（`data/`・Room のエンティティと DAO・マイグレーション・`ServerSync`・`FitLogBackup`）に触らない。
- 色は `ui/theme` の値を使い、画面ごとに色の値を直接書かない。
- 画像の中に文字（とくに日本語）を入れない。文字は Compose の `Text` で出す。
- 状態（良い・注意など）を色だけで伝えない。記号や言葉を添える。
