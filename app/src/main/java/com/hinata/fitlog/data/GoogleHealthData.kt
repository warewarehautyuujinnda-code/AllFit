package com.hinata.fitlog.data

import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Google Health の食事1回（ラズパイの gh_nutrition の写し）。
 * Google Health アプリで写真・音声から記録したもの。FitLog からは書き換えも削除もしない。
 */
@Serializable
data class GoogleHealthMeal(
    /** Google Health のデータポイントID */
    val id: String,
    /** 食べた時刻（例: 2026-12-14T12:30:00+09:00） */
    @SerialName("eaten_at") val eatenAt: String,
    /** 食べた日（yyyy-MM-dd） */
    val date: String,
    /** BREAKFAST / LUNCH / DINNER / SNACK など */
    @SerialName("meal_type") val mealType: String? = null,
    /** 料理名 */
    val name: String? = null,
    @SerialName("serving_amount") val servingAmount: Double? = null,
    @SerialName("serving_unit") val servingUnit: String? = null,
    val kcal: Double? = null,
    @SerialName("protein_g") val proteinG: Double? = null,
    @SerialName("fat_g") val fatG: Double? = null,
    @SerialName("carb_g") val carbG: Double? = null,
    @SerialName("fiber_g") val fiberG: Double? = null,
)

/**
 * Google Health の運動1回（ラズパイの gh_exercise_session の写し）。
 * Fitbit Air などが記録したもの。FitLog からは書き換えも削除もしない。
 */
@Serializable
data class GoogleHealthExercise(
    /** Google Health のデータポイントID */
    val id: String,
    /** 始めた時刻（例: 2026-12-13T07:00:00+09:00） */
    @SerialName("start_at") val startAt: String,
    @SerialName("end_at") val endAt: String,
    /** 始めた日（yyyy-MM-dd） */
    val date: String,
    /** RUNNING / TREADMILL_RUNNING / WALKING など */
    val type: String,
    val title: String? = null,
    @SerialName("distance_km") val distanceKm: Double? = null,
    val kcal: Double? = null,
    /** 一時停止を除いた時間(分) */
    @SerialName("active_minutes") val activeMinutes: Double? = null,
    @SerialName("avg_hr") val avgHr: Int? = null,
) {
    /** ラン（RUNNING・TREADMILL_RUNNING など）か。ラズパイの判定（exercise_type に RUN を含む）と同じ決め方 */
    val isRun: Boolean get() = "RUN" in type.uppercase(Locale.ROOT)
}

/** ラズパイの `GET /api/google-health` が返す中身 */
@Serializable
data class GoogleHealthData(
    /** 返した期間の最初の日（yyyy-MM-dd） */
    val from: String? = null,
    /** 返した期間の最後の日（yyyy-MM-dd） */
    val to: String? = null,
    /** ラズパイが最後に Google Health から取り込めた時刻 */
    @SerialName("last_fetched_at") val lastFetchedAt: String? = null,
    val nutrition: List<GoogleHealthMeal> = emptyList(),
    val exercise: List<GoogleHealthExercise> = emptyList(),
)

/** 端末に保存してある、最後にラズパイから取れた Google Health の写し */
@Serializable
data class CachedGoogleHealth(
    /** どのラズパイから取ったか（[ServerSyncRules.normalizeBase] でそろえた送り先） */
    val server: String,
    /** FitLog が取ってきた時刻（ISO-8601 のオフセット付き） */
    @SerialName("fetched_at") val fetchedAt: String,
    val data: GoogleHealthData,
)

/** 食事・ランの画面に出す「Google Health の写しがいつのものか」 */
data class GoogleHealthStatusUi(
    /** 送り先と合言葉が設定されているか。されていなければ設定の案内を出す */
    val configured: Boolean = false,
    /** FitLog が最後に取ってきた時刻（例: 12/14 12:05）。まだ一度も取れていなければ null */
    val fetchedAtLabel: String? = null,
    /** 取りに行っている途中なら true */
    val refreshing: Boolean = false,
    /** 最後に取りに行ったときの結果（失敗したときなど）。無ければ null */
    val message: String? = null,
)

/** ラズパイから取った結果 */
data class GoogleHealthResponse(
    val data: GoogleHealthData,
    /** 取り直しの結果の一言（取り直しを頼まなかったときは null） */
    val refreshMessage: String?,
    /** 取り直しを試みて失敗したら true（省かれた・うまくいった・頼まなかったときは false） */
    val refreshFailed: Boolean,
)

/**
 * Google Health の写しの、Android に依存しない決まりごと。
 * JVM の単体テスト（GoogleHealthRulesTest）でそのまま確かめられるように、ここにまとめてある。
 */
object GoogleHealthRules {

    /** サーバーで項目が増えても落ちないよう、知らない項目は無視する */
    val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    /** このアプリが読める返事の形の番号（サーバーの schema_version） */
    const val SUPPORTED_SCHEMA = 1

    /**
     * 何日分を取ってくるか。ランニングタブのグラフ（最長「1年」）と週・月の集計がそろう長さにする。
     * Fitbit Air を使い始めた 2026-10-15 より前はラズパイにも無い。
     */
    const val DAYS = 400

    /**
     * 取りに行く先（サーバーの GET /api/google-health）。
     * @param refresh true なら、返す前にラズパイが直近の食事・運動を Google Health から取り直す
     */
    fun url(base: String, refresh: Boolean): String =
        "${base.trimEnd('/')}/api/google-health?days=$DAYS" + if (refresh) "&refresh=1" else ""

    /**
     * サーバーの返事 `{"ok": true, "schema_version": 1, "nutrition": [...], "exercise": [...], ...}` を読む。
     * 形が違う・読めないときは、画面に出す理由を [Result.failure] で返す。
     */
    fun parse(body: String): Result<GoogleHealthResponse> = runCatching {
        val root = json.parseToJsonElement(body).jsonObject
        val ok = root["ok"]?.jsonPrimitive?.booleanOrNull ?: false
        require(ok) { root["message"]?.jsonPrimitive?.contentOrNull ?: "ラズパイが Google Health の記録を返しませんでした" }
        val schema = root["schema_version"]?.jsonPrimitive?.intOrNull
        require(schema == null || schema <= SUPPORTED_SCHEMA) {
            "ラズパイのほうが新しい形で返しています。FitLog を新しくしてください"
        }
        val data = runCatching { json.decodeFromJsonElement(GoogleHealthData.serializer(), root) }
            .getOrElse { error("Google Health の記録の形が読めませんでした") }
        val refresh = root["refresh"] as? JsonObject
        GoogleHealthResponse(
            data = data,
            refreshMessage = refresh?.get("message")?.jsonPrimitive?.contentOrNull,
            refreshFailed = refresh?.get("failed")?.jsonPrimitive?.booleanOrNull ?: false,
        )
    }

    fun encodeCache(cache: CachedGoogleHealth): String = json.encodeToString(CachedGoogleHealth.serializer(), cache)

    /** 保存してある写しを読む。読めなければ null（何も出さない） */
    fun decodeCache(text: String): CachedGoogleHealth? =
        runCatching { json.decodeFromString(CachedGoogleHealth.serializer(), text) }.getOrNull()

    /**
     * 画面に出してよい写し。送り先が変わっていたら、前のラズパイの写しは出さない
     * （「今日のおすすめ」と同じく、別のサーバーのデータを出し続けないため）。
     */
    fun visibleData(cache: CachedGoogleHealth?, settings: ServerSettings): GoogleHealthData? {
        if (cache == null || !settings.isConfigured) return null
        val current = ServerSyncRules.normalizeBase(settings.baseUrl) ?: return null
        return cache.data.takeIf { ServerSyncRules.normalizeBase(cache.server) == current }
    }

    /** 食事・ランの画面に出す状態をまとめる */
    fun statusOf(
        settings: ServerSettings,
        cache: CachedGoogleHealth?,
        refreshing: Boolean,
        message: String?,
        zone: ZoneId = ZoneId.systemDefault(),
    ): GoogleHealthStatusUi {
        val visible = cache?.takeIf { visibleData(it, settings) != null }
        return GoogleHealthStatusUi(
            configured = settings.isConfigured,
            fetchedAtLabel = visible?.let { timeLabel(it.fetchedAt, zone) },
            refreshing = refreshing,
            message = message,
        )
    }

    /** 時刻を「12/14 12:05」の形にする。読めなければ null */
    fun timeLabel(iso: String, zone: ZoneId = ZoneId.systemDefault()): String? = runCatching {
        OffsetDateTime.parse(iso).atZoneSameInstant(zone).format(TIME_LABEL)
    }.getOrNull()

    /** 食事の時刻を「12:30」の形にする。読めなければ null */
    fun clockLabel(iso: String, zone: ZoneId = ZoneId.systemDefault()): String? = runCatching {
        OffsetDateTime.parse(iso).atZoneSameInstant(zone).format(CLOCK_LABEL)
    }.getOrNull()

    /** 食事の種類の表示名。分からないものは null（出さない） */
    fun mealTypeLabel(mealType: String?): String? = when (mealType?.uppercase(Locale.ROOT)) {
        "BREAKFAST" -> "朝食"
        "LUNCH" -> "昼食"
        "DINNER" -> "夕食"
        "SNACK" -> "間食"
        else -> null
    }

    private val TIME_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("M/d H:mm", Locale.JAPAN)
    private val CLOCK_LABEL: DateTimeFormatter = DateTimeFormatter.ofPattern("H:mm", Locale.JAPAN)
}
