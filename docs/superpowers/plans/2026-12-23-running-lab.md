# ラン研究所（第1段） Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** ランニングタブに、走力の変化・今日の上限・脚トレの影響を論文と並べて出す「ラン研究所」を作る（Issue #152 / FR-19）。

**Architecture:** 計算は Android に依存しない `domain/RunningInsights.kt` にまとめ、入力は既存の `RunHistory` と筋トレの記録だけにする。画面は `ui/running/` に ViewModel と Composable を足し、`RunningScreen` の画面切り替えに1つ加える。並べ替え検定・Holm 法・判定の段階は `PersonalInsights.kt` のものを呼ぶ。

**Tech Stack:** Kotlin, Jetpack Compose, Room（読むだけ）, JUnit4

**Spec:** `docs/superpowers/specs/2026-12-23-running-lab-design.md`

## Global Constraints

- Room・`FitLogBackup`・`ServerSync`・ホーム画面・`PersonalInsights.kt` の結果は変えない。依存ライブラリを足さない。
- `today` は引数で受け取る。計算の中で `LocalDate.now()` を呼ばない。
- 表示文言は日本語で Composable に直接書く。色は `EspressoColors` か `MaterialTheme` を使い、状態は記号と言葉でも示す。
- 結論が出ていないうちは、比べた数字（ペース・平均）を画面に出さない。
- main に push しない。PR はマージしない。
- テストの実行（PowerShell、`<w>` は worktree の絶対パス）:
  `$env:JAVA_HOME = "C:\Program Files\Eclipse Adoptium\jdk-17.0.19.10-hotspot"; cmd /c "<w>\gradlew.bat -p <w> testDebugUnitTest --tests *RunningInsightsTest --console=plain"`

## Review Focus

1. 心拍計の読み違いで平均心拍が低い（例: 82）→ 使わない。換算ペースが異常な値にならない（Task 1）
2. FitLog の GPS と Fitbit が同じランを記録 → 1回と数え、心拍は Fitbit の値を使う（Task 1・2）
3. 未来の日付で手入力したラン → 今日の上限に入れない（Task 2）
4. Google Health の時刻や日付が読めない → そのランだけ除き、落ちない（Task 1）
5. 脚トレの記録が1件も無い → 「記録をためている途中」。全部のランを「脚トレなし」と数えない（Task 3）

---

### Task 1: 使えるランの選別と走力メーター

**Files:**
- Create: `app/src/main/java/com/hinata/fitlog/domain/RunningInsights.kt`
- Test: `app/src/test/java/com/hinata/fitlog/domain/RunningInsightsTest.kt`

**Interfaces:**
- Consumes: `RunHistory(records, fromGoogleHealth, linked)`, `GoogleHealthExercise`, `internal fun permutationPValue(a: List<Double>, b: List<Double>): Double`
- Produces:

```kotlin
data class HeartRateRun(val date: LocalDate, val startAt: Instant, val speedKmh: Double, val avgHr: Int)
fun heartRateRunsOf(history: RunHistory): List<HeartRateRun>          // startAt の古い順
internal fun adjustedSpeed(run: HeartRateRun, referenceHr: Double): Double

enum class RunningMeterStatus { NO_HEART_RATE, NOT_ENOUGH, DIFFERENT_EFFORT, UP, DOWN, UNCLEAR }
data class MeterWindow(val count: Int, val paceSecondsPerKm: Double?)
data class RunningMeter(
    val status: RunningMeterStatus,
    val referenceHr: Int?,
    val recent: MeterWindow,
    val previous: MeterWindow,
)
fun runningMeterOf(runs: List<HeartRateRun>, today: LocalDate): RunningMeter
```

決まった値: 平均心拍100以上 / 動いた時間15分以上 / 動いた時間 ÷ 経過時間が0.9以上 / `TREADMILL` を含む種類は除く / 中央値から±15拍以内 / 速さ0の心拍80 / 各期間4回以上 / 期間の平均心拍の差5拍まで / 変化2%以上 / p < 0.05。

- [ ] **Step 1: 落ちるテストを書く**

テスト用の部品: `ghRun(date, km, minutes, hr: Int?, type = "RUNNING", elapsed = minutes)` は 7:00 開始の `GoogleHealthExercise` を返す。`history(vararg)` は `runHistoryOf(emptyList(), list)`。`hrRun(date, speed, hr)` は `HeartRateRun` を返す。`today = LocalDate.of(2026, 12, 23)`。

```kotlin
// 使えるラン
`15分ちょうどは使い14分は使わない`            // sizes 1, 0
`休みが1割までなら使いそれより多ければ使わない`  // minutes=27/elapsed=30 → 1, minutes=26/elapsed=30 → 0
`トレッドミルは使わない`                       // TREADMILL_RUNNING → 0
`心拍が無いか100未満のランは使わない`           // null → 0, 82 → 0, 100 → 1
`時刻が読めないランだけ除いて残りは使う`        // startAt="?" と正常 → 1
`FitLogと重なったランはGoogleHealthの値で1回だけ使う`
// local dist=5.2, gh 5.0km/30分/150 → size 1, speedKmh == 10.0 (±1e-9)

// 換算
`基準と同じ心拍なら速さは変わらない`            // adjustedSpeed(hrRun(10.0,150),150.0) == 10.0
`心拍が高かったランは遅く換算する`              // (10.0, 160), ref 150 → 10.0*70/80 == 8.75

// メーター（特記が無ければ各期間6回・心拍150・速さは 1±0.01 の交互のばらつき）
`心拍付きのランが無ければその旨を出す`          // emptyList → NO_HEART_RATE
`片方が3回なら結論もペースも出さない`           // NOT_ENOUGH, recent.count==3, 両方の pace==null
`28日前のランは前の期間に入る`                 // today-27 → recent, today-28 → previous, today-55 → previous, today-56 → どちらにも無い
`強さが6拍違えば比べない`                      // 150 vs 156 → DIFFERENT_EFFORT, pace==null
`強さが5拍の違いなら比べる`                    // 150 vs 155 → DIFFERENT_EFFORT ではない
`同じ心拍で速くなっていれば上がっている`        // 9.0 → 9.6 → UP, referenceHr==150, recent.pace < previous.pace
`同じ心拍で遅くなっていれば下がっている`        // 9.6 → 9.0 → DOWN
`2パーセント未満の差は変化と言わない`           // 9.00 → 9.09 → UNCLEAR
`中央値から16拍離れたランは使わない`            // 150が11回と166が1回 → count の合計 11
`強く走っただけの人に変化ありと出すのはまれ`
// Random(seed) で60人: 24回/56日, hr=150+正規(8)+直近だけ+10, 速さ=9*(hr-100)/50*exp(正規(0.035)), 走力は一定
// 本人の「速さ0の心拍」が、計算で仮に置いた80と違う(100の)人でも誤らないことを見る
// UP または DOWN が 6人以下
```

- [ ] **Step 2: 実行して、`RunningInsights` が無いため失敗することを見る**
- [ ] **Step 3: 上の署名どおりに実装する**
  - 走る対象は `history.fromGoogleHealth.values + history.linked.values`。速さは `distanceKm / activeMinutes * 60`。`activeMinutes` が無ければ除く。
  - 直近は `today-27..today`、前は `today-55..today-28`。基準心拍はこの56日間の中央値（偶数個なら真ん中2つの平均）、表示は四捨五入。
  - ±15拍で除いたあとに、回数 → 強さの差 → 変化の順で見る。`runs` が空のときだけ `NO_HEART_RATE`。
  - 期間のペースは `3600 / 換算した速さの平均`。`UP`・`DOWN`・`UNCLEAR` 以外では `null`。
  - ファイルの頭に、「1拍で進む距離」を使わない理由（強く走るだけで良く見える）を書く。
- [ ] **Step 4: 実行して、すべて通ることを見る**
- [ ] **Step 5: Commit** `ラン研究所: 同じ心拍に換算したペースで走力の変化を計算する (#152)`

### Task 2: 今日の上限

**Files:**
- Modify: `app/src/main/java/com/hinata/fitlog/domain/RunningInsights.kt`
- Test: `app/src/test/java/com/hinata/fitlog/domain/RunningInsightsTest.kt`

**Interfaces:**
- Consumes: `RunHistory.records: List<RunningEntity>`
- Produces:

```kotlin
/** [longestKm]・[limitKm] は、30日間に3回未満なら null。[todayKm] は今日1回に走った最長 */
data class TodayLimit(val runCount: Int, val longestKm: Double?, val limitKm: Double?, val todayKm: Double?) {
    val exceeded: Boolean   // limitKm と todayKm があり、todayKm > limitKm
}
fun todayLimitOf(records: List<RunningEntity>, today: LocalDate): TodayLimit
```

- [ ] **Step 1: 落ちるテストを書く**

```kotlin
`直近30日の最長に1割足す`                    // 4.0, 6.0, 5.0 → longest 6.0, limit 6.6
`上限は切り捨てる`                          // 最長 5.25 → 5.7（5.775 を切り捨て）
`2回なら数字を出さない`                      // runCount==2, longest==null, limit==null
`30日前は入れ31日前は入れない`               // today-30 に 8.0 → 入る / today-31 に 8.0 → 入らない
`今日のランは上限の計算に入れず超えたことだけ出す` // 過去最長6.0、今日 7.0 → limit 6.6, todayKm 7.0, exceeded
`今日2回走っても合計では見ない`              // 今日 4.0 と 4.0 → todayKm 4.0, exceeded==false
`未来の日付と読めない日付は無視する`          // 明日 20.0, "abc" 20.0 → limit は変わらない
`同じランを2回数えない`                      // runHistoryOf(local 6.0, gh 6.0 同日) + 2回 → runCount==3
```

- [ ] **Step 2: 実行して失敗を見る**
- [ ] **Step 3: 実装する。** 期間は `today-30..today-1`、距離は有限で0より大きいものだけ。切り捨ては `floor(最長 * 1.1 * 10 + 1e-6) / 10`（6.0 × 1.1 の計算誤差で 6.5 にしないため）。
- [ ] **Step 4: 実行して通ることを見る**
- [ ] **Step 5: Commit** `ラン研究所: 直近30日の最長から今日の上限を出す (#152)`

### Task 3: 脚トレのあとのラン

**Files:**
- Modify: `app/src/main/java/com/hinata/fitlog/domain/RunningInsights.kt`
- Test: `app/src/test/java/com/hinata/fitlog/domain/RunningInsightsTest.kt`

**Interfaces:**
- Consumes: `heartRateRunsOf`, `adjustedSpeed`, `runningMeterOf`, `todayLimitOf`, `bodyPartOf(StrengthEntity)`, `BodyPart.LEG`, `InsightVerdict`, `InsightGroup`, `INSIGHT_MIN_GROUP`（8）, `permutationPValue`, `holmAdjust`
- Produces:

```kotlin
/** [after] は脚トレの1〜2日後、[others] はそれ以外。meanPct はプラスなら普段より速い */
data class LegRunFinding(val verdict: InsightVerdict, val after: InsightGroup, val others: InsightGroup, val note: String?)
fun legRunFindingOf(runs: List<HeartRateRun>, strength: List<StrengthRecordWithSets>): LegRunFinding

data class RunningInsights(val meter: RunningMeter, val limit: TodayLimit, val leg: LegRunFinding)
fun runningInsightsOf(history: RunHistory, strength: List<StrengthRecordWithSets>, today: LocalDate): RunningInsights
```

- [ ] **Step 1: 落ちるテストを書く**

```kotlin
`脚トレの1日後と2日後だけを脚トレ後に数える`
// 十分な数のランの中で、脚トレの同じ日 → どちらにも無い、1日後・2日後 → after、3日後 → others（count で確かめる）
`脚以外の筋トレは数えない`                    // CHEST だけ → after.count==0 かつ others.count==0
`脚トレの記録が無ければ記録をためている途中`    // emptyList → NOT_ENOUGH, 両方 0
`脚トレを始める前のランは使わない`             // 最初の脚トレより前のラン → others に入らない
`片方が7回なら平均を出さず8回なら比べる`       // 7 → NOT_ENOUGH, meanPct==null, note に「あと1回」/ 8 → NOT_ENOUGH ではない
`脚トレのあと5パーセント遅い人には傾向を出す`   // 60回, 効果 -5%, ばらつき ±1.5% → LIKELY, 差が -7.0..-3.0
`影響の無い人に傾向と言うのはまれ`             // 60人, 効果0 → LIKELY が 6人以下
`全体で伸びているだけなら調子は0付近`          // 毎回 +0.05km/h, 脚トレは交互 → 両方の meanPct が ±0.2 以内
`記録が空でも落ちない`                        // runningInsightsOf(RunHistory(), emptyList(), today) → NO_HEART_RATE, limit null, NOT_ENOUGH
```

- [ ] **Step 2: 実行して失敗を見る**
- [ ] **Step 3: 実装する**
  - 基準心拍は使えるラン全体の中央値。±15拍で除き、同じ日の換算した速さを平均して1日1つの値にする。
  - 前後の比べ方: 各最大3回・45日以内、前後を同じ回数にそろえ、2回未満なら使わない。除外する日（同じ日に脚トレなど）も「前後の回」としては使う。
  - 使うのは最初の脚トレの日より後のランだけ。
  - 判定: 差1.5%以上かつ補正後 p < 0.05 → `LIKELY`、差1.5%以上かつ p < 0.10 → `HINT`、それ以外 → `NO_DIFFERENCE`。p は `holmAdjust` を通す。
  - `note` は `「脚トレの1〜2日後」があと3回で比べられます` の形。両方足りなければ「、」でつなぐ。
- [ ] **Step 4: 実行して通ることを見る**
- [ ] **Step 5: Commit** `ラン研究所: 脚トレのあとのランが重いかを計算する (#152)`

### Task 4: 画面・入口・決まりごと

**Files:**
- Create: `app/src/main/java/com/hinata/fitlog/ui/running/RunningInsightViewModel.kt`
- Create: `app/src/main/java/com/hinata/fitlog/ui/running/RunningInsightScreen.kt`
- Modify: `app/src/main/java/com/hinata/fitlog/ui/running/RunningScreen.kt`
- Modify: `AGENTS.md`（「じぶん研究所」の節の次）, `要件定義書_FitLog.md`（リポジトリ直下。FR-17 の行の後ろと画面一覧）

**Interfaces:**
- Consumes: `runningInsightsOf`, `runHistoryOf`, `currentDateFlow()`, `FitLogApp.database`, `FitLogApp.googleHealthData`, `formatPace`, `formatAmount`, `formatDelta`
- Produces: `RunningInsightUi(loading: Boolean = true, insights: RunningInsights? = null)`, `RunningInsightViewModel.ui: StateFlow<RunningInsightUi>`, `@Composable fun RunningInsightScreen(onBack: () -> Unit, viewModel: RunningInsightViewModel = viewModel())`

- [ ] **Step 1: ViewModel を作る。** `InsightViewModel` と同じ形で、筋トレ・ラン・Google Health・今日の日付を `combine` し、`flowOn(Dispatchers.Default)` を付ける。
- [ ] **Step 2: 画面を作る。** `InsightScreen` と同じ部品（`EspressoCard`・`EspressoNestedPanel`・出典の `TextButton`）で、走力メーター → 今日の上限 → 脚トレのあとのラン → 次の実験 → 注意書きの順に並べる。文言は次のとおり。

| 場所 | 文言 |
|---|---|
| 冒頭 | 論文で言われていることを、自分のランで確かめます。 |
| メーター `UP` / `DOWN` / `UNCLEAR` | ↑ 上がっています / ↓ 下がっています / – はっきりした変化は見えません |
| 同・数字 | 心拍150のとき 6'12"/km（その前の4週は 6'21"/km） |
| 同・回数 | 使ったラン: 直近4週 9回・その前の4週 8回 |
| `NOT_ENOUGH` | … 記録をためている途中 / 4週ごとに4回以上で比べられます（心拍付き・15分以上のラン） |
| `DIFFERENT_EFFORT` | … 走る強さが違うので、まだ比べられません |
| `NO_HEART_RATE` | … Google Health のランが届くと使えます |
| メーターの注意 | 涼しくなった、コースが平らになった、だけでも良く出ます。論文の考え方を参考にした簡易版で、論文の指数とは式が違います。 |
| メーターの論文 | 論文では: 心拍と速さから出した指数の変化は、最大酸素摂取量などの変化と中くらいに関係していた |
| 出典 | Vesterinen ほか 2014（市民ランナー45人） → `https://pubmed.ncbi.nlm.nih.gov/24345970/` |
| 上限 | 6.6 km / 直近30日の最長 6 km + 10%（1回の距離） |
| 上限なし | 直近30日のランが少ないので、目安を出せません（あと1回） |
| 超えたとき | ! 今日のラン 7 km は、この目安を超えています |
| 上限の注意 | ここまで走ろうという目標ではありません。上限内でも、けがをしないとは限りません。痛みがあれば休んでください。 |
| 上限の論文 | 論文では: 1回の距離が直近30日の最長を10%超えると、使いすぎによる故障の発生率が高かった |
| 出典 | Schuster Brandt Frandsen ほか 2025（5,205人の追跡） → `https://pubmed.ncbi.nlm.nih.gov/40623829/` |
| 脚トレの組 | 脚トレの1〜2日後 / それ以外 |
| 脚トレの％の説明 | ％は、同じ心拍に換算した速さが、前後の回の平均よりどれだけ速いか・遅いかです。 |
| 脚トレの論文 | 論文では: 慣れていない人では、筋トレのあと最大48時間、走りの負担が増えた |
| 出典 | Doma ほか 2019（男性10人の実験） → `https://pubmed.ncbi.nlm.nih.gov/31165339/` |
| 次の実験（`NOT_ENOUGH` か `HINT` のときだけ） | 脚トレの翌日と、3日以上空けた日に、同じコースを同じきつさで走る |
| 末尾 | 記録を見比べた結果なので、原因とは限りません。 |

- [ ] **Step 3: 入口を付ける。** `RunningRoute.Insight`（Saver のキーは `"insight"`）を足し、`RunningChart` の直後に、筋トレ版と同じ形の `OutlinedButton`（`Icons.Filled.Science`、「ラン研究所」）を置く。端末の戻る操作と画面の戻るは、どちらも `Main` に戻す。
- [ ] **Step 4: 決まりごとを書く。** `AGENTS.md` に「ラン研究所（FR-19）」を足す: 1拍あたりの距離に戻さない理由、条件を足すときは Holm 法に含める、上限は目標ではない、Room と書き出しに入れない。要件定義書に FR-19 の行を足す。
- [ ] **Step 5: すべての単体テストとビルドを通す。** `testDebugUnitTest assembleDebug` → `BUILD SUCCESSFUL`、failures 0。
- [ ] **Step 6: エミュレータで見る。** `adb -s emulator-5554` を明示し、`uiautomator dump` の文字で、ランタブ → ラン研究所 → 3枚のカード → 戻る、を確かめる。手入力のランを3回入れて上限の数字が出ることも見る。実機には入れない。心拍付きの表示は、ラズパイが無いと出せないので単体テストで代える。
- [ ] **Step 7: Commit** `ランニング: ラン研究所の画面を追加 (#152)`
- [ ] **Step 8: PR を出す。** `Closes #152`、確認できたことと、できなかったこと（本人の実データ、気温の影響）を書く。マージはしない。
