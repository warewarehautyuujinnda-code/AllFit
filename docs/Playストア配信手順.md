# Google Play 内部テストへの自動配信セットアップ手順

`main` へ PR をマージするだけで、GitHub Actions がテスト・署名済み AAB のビルド・Google Play の **内部テスト（`internal` トラック）** へのアップロードまで自動で行い、スマホ側も Google Play の自動更新で最新化されるようにするための手順です。

## この運用の方針と前提

- **一般公開（本番リリース）はしません。**
  - 内部テスト（招待した自分の Google アカウントだけ）で運用するため、ストア検索にも出ず、氏名や住所が一般ユーザーに公開されることはありません。
  - ただし、Google Play デベロッパーアカウント作成時に **Google 社への本人確認（公的身分証・住所・電話番号）と登録料 \$25（買い切り）** は必要です。
- **移行前でも既存運用は壊れません。**
  - GitHub Secrets が未設定の間は、Play 配信ステップは自動でスキップされ、従来のサイドロード用 `fitlog.apk`（`latest` リリース）の配布がそのまま動き続けます。
- **提出前の確認事項（`targetSdk` 要件）**
  - 2026 年 8 月 31 日以降、Google Play へ新規提出・更新するアプリは **Android 16（`targetSdk = 36`）以上** が必須になっています。
  - 現在 `app/build.gradle.kts` は `targetSdk = 35` のため、Play Console で審査を伴う提出（手順 5 のドラフト解除など）を行う前に、`compileSdk` / `targetSdk` を 36 へ上げる別 PR を先に入れておくとスムーズです。

---

## ステップ 1: Google Play Console アカウントを作る

1. [Google Play Console](https://play.google.com/console/) に自分の Google アカウントでログインし、**個人アカウント** を作成する（登録料 \$25）。
2. 画面の案内に沿って、本人確認（公的身分証・住所・電話番号・メールアドレス認証）を完了する。

---

## ステップ 2: アップロード用の署名鍵を作る（PC で 1 回だけ）

公開リポジトリにある `keystore/debug.keystore` は Play ストアでは使えません。
自分専用のアップロード鍵を新しく作り、GitHub Secrets に登録します。

```bash
keytool -genkeypair -v \
  -keystore play-upload.jks \
  -keyalg RSA \
  -keysize 2048 \
  -validity 10000 \
  -alias fitlog-upload
```

- パスワード（ストアパスワード・鍵パスワード）は控えておく。
- **`play-upload.jks` は絶対に Git にコミットしないこと。** PC の安全な場所（パスワードマネージャー等）にバックアップしておく。
- Base64 文字列に変換してクリップボードや一時テキストに出す（GitHub Secret 登録用）：

```bash
# macOS / Linux
base64 -w 0 play-upload.jks
# macOS で -w が無い場合
base64 -i play-upload.jks | tr -d '\n'
```

---

## ステップ 3: GitHub Secrets に署名情報を登録する

GitHub リポジトリの **Settings → Secrets and variables → Actions → Repository secrets** に、まず次の 4 つを登録します。

| Secret 名 | 値 |
|---|---|
| `PLAY_KEYSTORE_BASE64` | ステップ 2 で Base64 変換した `play-upload.jks` の文字列 |
| `PLAY_KEYSTORE_PASSWORD` | `keytool` で設定したストアパスワード |
| `PLAY_KEY_ALIAS` | `fitlog-upload`（`keytool` の `-alias` で指定した名前） |
| `PLAY_KEY_PASSWORD` | `keytool` で設定した鍵パスワード |

この 4 つを登録して GitHub Actions の **Build APK** を `main` で実行（Actions タブ → **Build APK** → **Run workflow**）すると、署名済み AAB（`fitlog-play-aab-<番号>`）が Artifacts に生成されます。

---

## ステップ 4: Play Console でアプリを作成し、初回 AAB を手動アップロードする

Google Play Developer API の仕様上、**最初の 1 ビルド目だけは Play Console の Web 画面から手動アップロード** する必要があります。

1. Play Console で **アプリを作成** する（アプリ名: `FitLog`、無料アプリ）。
2. **テストとリリース → テスト → 内部テスト** を開く。
   - テスター一覧に自分の Google アカウント（メールアドレス）を追加し、保存する。
3. **新しいリリースを作成** を押し、Google Play アプリ署名（Play App Signing）を有効にしたうえで、ステップ 3 で Actions の Artifacts からダウンロードした `app-release.aab` をアップロードして保存・公開する。
   - ※パッケージ名 `com.hinata.fitlog` は AAB から自動で登録されます。万が一すでに別アカウントで使われていると表示された場合は、`app/build.gradle.kts` の `applicationId` を見直す必要があります。
4. 内部テスト画面の **テスター** タブにある参加リンクをスマホで開き、テスター参加を承認すると Play ストアから FitLog を入れられるようになります。

---

## ステップ 5: ドラフト状態を解除する（API 自動公開を通すための重要ポイント）

Play Console にアプリを作った直後はアプリ全体が **「ドラフト（Draft）」状態** になっており、この間は Google Play Developer API から `status: completed`（自動公開）を送ると次のエラーになります。

> `Only releases with status draft may be created on draft app.`

これを解消して完全自動配信にするため、**初回だけ次の手順でドラフト状態を解除** します。

1. Play Console ダッシュボードの必須項目を埋める：
   - プライバシーポリシー URL（GitHub 上のページ等）
   - アプリのアクセス権限・広告（なし）・コンテンツのレーティング・ターゲットユーザー・データセーフティ・ヘルスアプリ申告・ストア掲載情報の仮入力
2. **クローズドテスト（アルファ）** に自分 1 人だけテスター登録し、同じ AAB で 1 回審査を申請して通す。
   - 本番リリースではないため、12 人 × 14 日の要件は不要で、ストアの一般検索にも出ません。
3. クローズドテストの審査が通ってアプリがドラフト状態でなくなれば、以降は **内部テスト（`internal` トラック）に対して API から `completed` で即自動公開** できるようになります。

> **一時的な回避策**: ドラフト解除が終わる前に API アップロードだけ先に試したい場合は、GitHub の **Settings → Secrets and variables → Actions → Variables** に `PLAY_RELEASE_STATUS` = `draft` を入れると下書きとしてアップロードされます。ドラフト解除後にこの Variable を削除（または `completed` に変更）してください。

---

## ステップ 6: Google Cloud サービスアカウントを連携して完全自動化する

1. [Google Cloud Console](https://console.cloud.google.com/) でプロジェクトを作成（または既存を選択）し、**Google Play Android Developer API**（`androidpublisher.googleapis.com`）を有効化する。
2. **IAM と管理 → サービスアカウント** で新しいサービスアカウントを作成し、JSON 形式の秘密鍵をダウンロードする。
3. Play Console の **ユーザーと権限 → 新しいユーザーを招待** に、作成したサービスアカウントのメールアドレスを追加し、FitLog アプリに対して **「リリースを作成・編集する」「テストトラックにリリースする」** 権限を付与する。
4. ダウンロードした JSON ファイルの中身（全文）を、GitHub の **Repository secrets** に次の名前で登録する。

| Secret 名 | 値 |
|---|---|
| `PLAY_SERVICE_ACCOUNT_JSON` | サービスアカウントの JSON キー全文 |

5. GitHub Actions タブ → **Build APK** → **Run workflow**（`main`）を実行し、サマリーに **「内部テスト（`internal` トラック）へ自動アップロード完了」** と出れば設定完了です。

---

## ステップ 7: スマホの既存データを安全に移行する（初回のみ）

サイドロード版（`debug.keystore` 署名）と Play ストア版（Play App Signing 署名）は署名が異なるため、最初の 1 回だけ入れ直しが必要です。**毎日の実データを守るため、必ず先にバックアップしてください。**

1. 今入っている FitLog を開き、**データタブ → 「JSON で書き出す」** でバックアップファイルを保存する。
2. サイドロード版の FitLog をアンインストールする。
3. Google Play ストア（内部テストの参加リンク経由）から FitLog をインストールする。
4. FitLog を開き、**データタブ → 「JSON から読み込む」** でバックアップを復元する。
   - 自宅ラズパイの送り先・合言葉を使っている場合は、設定画面で入れ直す。

これで移行完了です。以後は **PR をマージするだけ** で数分後にスマホの Play ストアから自動更新されます。

---

## 任意の Repository Variables

普段は設定不要ですが、次の 2 つを GitHub の **Settings → Secrets and variables → Actions → Variables** で上書きできます。

| Variable 名 | 既定値 | 用途 |
|---|---|---|
| `PLAY_RELEASE_STATUS` | `completed` | ドラフト状態のあいだ一時的に `draft` へ切り替えたいときに使う |
| `PLAY_VERSION_CODE_OFFSET` | `0` | 将来ワークフローを作り直して `run_number` がリセットされた際、`versionCode` を底上げするために使う（0 以上の整数） |

---

## マージ前のブランチを試したいとき（`FitLog 試用`）

Play ストア移行後は本番アプリ（`com.hinata.fitlog`）へブランチ版 APK を上書きできなくなりますが、代わりにブランチのビルドは **別アプリ（`FitLog 試用` / `com.hinata.fitlog.preview`）** として生成されます。

- 本番の FitLog とスマホ内で共存するため、毎日の実データに影響させずに新機能を試せます。
- 試用が終わったら「FitLog 試用」だけアンインストールしてください。
