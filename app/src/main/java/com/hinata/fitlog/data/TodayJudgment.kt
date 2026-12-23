package com.hinata.fitlog.data

import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * ラズパイ（FitLog サーバー）の judge.py が出す「今日のおすすめ」。
 * サーバーの `GET /api/judgment` が返す `judgment` の中身のうち、ホーム画面に出す分だけを読む。
 * サーバー側で項目が増えても読めるよう、知らない項目は無視する（[JudgmentRules.json]）。
 */
@Serializable
data class TodayJudgment(
    /** 判定した日（yyyy-MM-dd） */
    val date: String,
    val readiness: Readiness,
    val strength: StrengthAdvice = StrengthAdvice(),
    val run: RunAdvice = RunAdvice(),
    val deload: DeloadAdvice? = null,
)

/** 朝のコンディション */
@Serializable
data class Readiness(
    /** normal（通常）/ easy（控えめ）/ recovery（回復）/ nodata（データなし） */
    val status: String,
    /** 画面に出す名前（通常・控えめ・回復・データなし） */
    val label: String,
    /** そう判定した理由（例: 睡眠が 5時間22分（6時間未満）） */
    val flags: List<ReadinessFlag> = emptyList(),
    /** 補足（例: HRV は平常値をためている途中です） */
    val notes: List<String> = emptyList(),
)

@Serializable
data class ReadinessFlag(val text: String)

/** 今日の筋トレ */
@Serializable
data class StrengthAdvice(
    /** 今日やる日なら true */
    val today: Boolean = false,
    /** 今日はもう記録済みなら true */
    val done: Boolean = false,
    /** 見出し（例: 今日は 背中・二頭（控えめ）） */
    val message: String = "",
    val exercises: List<ExerciseAdvice> = emptyList(),
    val notes: List<String> = emptyList(),
    /** 本人が選び直すための選択肢（部位 × 調子）。fitlog-server v12 から。今日もう記録があれば空 */
    val options: List<StrengthOption>? = null,
    /** 選ばないときの調子（[MENU_NORMAL] / [MENU_EASY]）。コンディションが控えめ・回復の日は easy */
    @SerialName("default_intensity") val defaultIntensity: String = MENU_NORMAL,
    @SerialName("warmup_minutes") val warmupMinutes: Double = 5.0,
    /** 1回で1部位にやるセット数の上限。時間が余ってもこれ以上は足さない */
    @SerialName("session_sets_cap") val sessionSetsCap: Int = 10,
)

const val MENU_NORMAL = "normal"
const val MENU_EASY = "easy"

/** 部位の選択肢1つ（例: 胸・三頭） */
@Serializable
data class StrengthOption(
    /** chest_day / back_day / leg_day など。選んだものを覚えておくのに使う */
    val day: String,
    val label: String,
    /** その日の中心の部位（BodyPart の id）。時間が足りないときは、この部位の種目を優先して残す */
    @SerialName("main_part") val mainPart: String = "",
    /** ラズパイの今日のおすすめなら true */
    val recommended: Boolean = false,
    /** 前にこの部位をやった日（yyyy-MM-dd） */
    @SerialName("last_date") val lastDate: String? = null,
    @SerialName("min_rest_days") val minRestDays: Int = 2,
    /** 選ぶ前に知っておくこと（例: 睡眠不足の日は脚の筋力が落ちやすい） */
    val cautions: List<String> = emptyList(),
    /** 調子（[MENU_NORMAL] / [MENU_EASY]）ごとのメニュー */
    val menus: Map<String, StrengthMenu> = emptyMap(),
    /** この部位をやる場合のランの案内 */
    val run: RunAdvice? = null,
)

@Serializable
data class StrengthMenu(
    val exercises: List<ExerciseAdvice> = emptyList(),
    /** 時間が余ったときに足せる種目 */
    val extras: List<ExerciseAdvice> = emptyList(),
    val notes: List<String> = emptyList(),
    /** 「あと何セット足す」の案内。時間を選んだときは矛盾するので出さない */
    @SerialName("volume_notes") val volumeNotes: List<String> = emptyList(),
)

/** 種目ごとの今日の目標 */
@Serializable
data class ExerciseAdvice(
    val exercise: String,
    /** 重さを上げる / 据え置き / 回数を伸ばす / 下げる / 初回 */
    val action: String = "",
    /** 例: 52.5kg × 6〜12回 / 45kg × 12/11/10回（セットごとの回数） */
    val target: String = "",
    /** 今日のセット数（例: 3）。ホームからタップして記録画面を開くとき、この数だけセットの行を作る */
    val sets: Int? = null,
    /** 目安の RPE（例: 7〜9） */
    val rpe: String = "",
    /** 前回の記録（例: 50kg × 12/12/12回（最後 RPE 8）） */
    val last: String = "",
    val reason: String = "",
    /** 部位（BodyPart の id）・種類（多関節 / 単関節）・かかる時間の目安。メニューを時間に合わせるのに使う */
    val part: String? = null,
    val kind: String = "",
    @SerialName("minutes_per_set") val minutesPerSet: Double = 3.0,
    @SerialName("setup_minutes") val setupMinutes: Double = 1.5,
)

/** 今日のラン */
@Serializable
data class RunAdvice(
    val today: Boolean = false,
    val message: String = "",
    val notes: List<String> = emptyList(),
)

/** デロード（疲れを抜く週）のすすめ。無ければ message は null */
@Serializable
data class DeloadAdvice(val message: String? = null)

/** 端末に保存してある、最後に取れた「今日のおすすめ」 */
data class CachedJudgment(
    /** サーバーが返した `judgment` の JSON（そのまま保存しておき、読むときに [JudgmentRules.parse] する） */
    val json: String,
    /** 取ってきた日時（ISO-8601 のオフセット付き） */
    val fetchedAt: String,
)

/** ホーム画面の「今日のおすすめ」カードに出すもの */
data class TodayRecommendationUi(
    /** 送り先と合言葉が設定されているか。されていなければ、設定の案内だけを出す */
    val configured: Boolean = false,
    /** 表示する判定。まだ一度も取れていなければ null */
    val judgment: TodayJudgment? = null,
    /** 今日の判定なら true。前の日の判定を出しているときは false */
    val isToday: Boolean = false,
    /** 判定した日（例: 12/16（水）） */
    val dateLabel: String? = null,
    /** 取ってきた時刻（例: 12/16 7:30） */
    val fetchedAtLabel: String? = null,
    /** 取りに行っている途中なら true */
    val refreshing: Boolean = false,
    /** 最後に取りに行ったときの結果（失敗したときなど）。無ければ null */
    val message: String? = null,
)

/**
 * 「今日のおすすめ」の、Android に依存しない決まりごと。
 * JVM の単体テスト（JudgmentRulesTest）でそのまま確かめられるように、ここにまとめてある。
 */
object JudgmentRules {

    /** サーバーの返事を読むときの設定。サーバーで項目が増えても落ちないよう、知らない項目は無視する */
    val json = Json { ignoreUnknownKeys = true }

    /** このアプリが読める返事の形の番号（サーバーの schema_version） */
    const val SUPPORTED_SCHEMA = 1

    /** 「今日のおすすめ」を取りに行く先（サーバーの GET /api/judgment） */
    fun judgmentUrl(base: String): String = "${base.trimEnd('/')}/api/judgment"

    /**
     * サーバーの返事 `{"ok": true, "schema_version": 1, "judgment": {...}}` から `judgment` の JSON を取り出す。
     * 形が違う・読めないときは、画面に出す理由を [Result.failure] で返す。
     */
    fun extractJudgment(body: String): Result<String> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        require(ok) { "サーバーが判定を返しませんでした" }
        val schema = root["schema_version"]?.jsonPrimitive?.intOrNull
        require(schema == null || schema <= SUPPORTED_SCHEMA) {
            "ラズパイのほうが新しい形で返しています。FitLog を新しくしてください"
        }
        val judgment = root["judgment"] as? JsonObject ?: error("返事に判定が入っていません")
        val text = judgment.toString()
        parse(text) ?: error("判定の形が読めませんでした")
        text
    }

    /** 保存してある `judgment` の JSON を読む。読めなければ null（画面には何も出さない） */
    fun parse(judgmentJson: String): TodayJudgment? =
        runCatching { json.decodeFromString(TodayJudgment.serializer(), judgmentJson) }.getOrNull()

    /** サーバーの返事から、画面に出す一言（message）を取り出す。読めなければ null */
    fun messageOf(body: String): String? = runCatching {
        json.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
    }.getOrNull()

    /** ホーム画面のカードに出すものをまとめる */
    fun uiStateOf(
        configured: Boolean,
        cached: CachedJudgment?,
        today: LocalDate,
        refreshing: Boolean = false,
        message: String? = null,
        zone: ZoneId = ZoneId.systemDefault(),
    ): TodayRecommendationUi {
        val judgment = cached?.let { parse(it.json) }
        val date = judgment?.let { runCatching { LocalDate.parse(it.date) }.getOrNull() }
        return TodayRecommendationUi(
            configured = configured,
            judgment = judgment,
            isToday = date == today,
            dateLabel = date?.let(::dateLabel),
            fetchedAtLabel = cached?.let { fetchedAtLabel(it.fetchedAt, zone) },
            refreshing = refreshing,
            message = message,
        )
    }

    /** 12/16（水） */
    fun dateLabel(date: LocalDate): String =
        "${date.monthValue}/${date.dayOfMonth}（${WEEKDAYS[date.dayOfWeek.value - 1]}）"

    /** 取ってきた時刻を「12/16 7:30」の形にする。読めなければ null */
    fun fetchedAtLabel(iso: String, zone: ZoneId = ZoneId.systemDefault()): String? = runCatching {
        OffsetDateTime.parse(iso).atZoneSameInstant(zone).format(FETCHED_AT)
    }.getOrNull()

    /** 状態のしるし。色だけで伝えないよう、カードでは名前と一緒に出す */
    fun glyphOf(status: String): String = when (status) {
        "normal" -> "✓"
        "easy" -> "!"
        "recovery" -> "休"
        else -> "?"
    }

    /** 種目ごとの判断に付ける矢印など（例: ↑ 重さを上げる） */
    fun actionLabel(action: String): String = when (action) {
        "重さを上げる" -> "↑ 重さを上げる"
        "下げる" -> "↓ 下げる"
        "回数を伸ばす" -> "＋ 回数を伸ばす"
        "据え置き" -> "→ 据え置き"
        else -> action
    }

    private val WEEKDAYS = listOf("月", "火", "水", "木", "金", "土", "日")
    private val FETCHED_AT: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d H:mm", Locale.JAPAN)
}
