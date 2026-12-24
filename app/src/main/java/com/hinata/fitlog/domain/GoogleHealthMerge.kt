package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthExercise
import com.hinata.fitlog.data.GoogleHealthMeal
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.RunningEntity
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * FitLog で手入力・GPS計測した記録と、ラズパイから取った Google Health の写しを合わせる処理。
 * Android に依存しない素の Kotlin なので、単体テスト（GoogleHealthMergeTest）でそのまま確かめられる。
 *
 * - 食事: 手入力の食事と Google Health の食事は別々に記録したものとして、両方を足す。
 * - ラン: Fitbit Air も同じランを記録するので、FitLog の記録と同じランは1回として数える（[runHistoryOf]）。
 */

/** 食事の一覧の1行。手入力（消せる）と Google Health の写し（FitLog からは消せない）がある */
sealed interface MealListItem {
    /** 一覧のキー。手入力と Google Health で ID がぶつからないよう、種類ごとに頭を付ける */
    val key: String
    val date: String

    data class Manual(val meal: MealEntity) : MealListItem {
        override val key: String get() = "fitlog:${meal.id}"
        override val date: String get() = meal.date
    }

    data class FromGoogleHealth(val meal: GoogleHealthMeal) : MealListItem {
        override val key: String get() = "googlehealth:${meal.id}"
        override val date: String get() = meal.date
    }
}

/**
 * 食事の一覧（新しい日が上）。同じ日の中は時刻の新しい順。
 * 手入力は入力した日時（[MealEntity.createdAt]）、Google Health は食べた時刻で並べる。時刻が分からないものは下。
 */
fun mealListOf(meals: List<MealEntity>, googleHealthMeals: List<GoogleHealthMeal>): List<MealListItem> {
    val items = meals.map { MealListItem.Manual(it) } + googleHealthMeals.map { MealListItem.FromGoogleHealth(it) }
    return items.sortedWith(
        compareByDescending<MealListItem> { it.date }
            .thenByDescending(nullsFirst<Instant>()) { it.instantOrNull() },
    )
}

private fun MealListItem.instantOrNull(): Instant? = when (this) {
    is MealListItem.Manual -> meal.createdAt?.let(::parseInstant)
    is MealListItem.FromGoogleHealth -> parseInstant(meal.eatenAt)
}

/**
 * その日の食事がどこから来たか（例: 「Google Health 3件・手入力 1件」）。ホームと食事タブの合計に添える。
 * 0 kcal のときに「記録が無いのか、取れていないのか」が分かるよう、件数で出す。
 */
fun mealSourceLabel(manualCount: Int, googleHealthCount: Int): String = when {
    manualCount > 0 && googleHealthCount > 0 -> "Google Health ${googleHealthCount}件・手入力 ${manualCount}件"
    googleHealthCount > 0 -> "Google Health ${googleHealthCount}件"
    manualCount > 0 -> "手入力 ${manualCount}件"
    else -> "今日の食事はまだありません"
}

/**
 * PFC バランス（たんぱく質・脂質・炭水化物から取ったエネルギーの割合、%）。
 * 1g あたり P 4kcal・F 9kcal・C 4kcal で換算し、3つの合計がちょうど100になるように丸める。
 */
data class PfcBalance(val proteinPct: Int, val fatPct: Int, val carbsPct: Int)

/** PFC がどれも入っていなければ（0g なら）null */
fun pfcBalanceOf(totals: MealTotals): PfcBalance? {
    val energies = listOf(totals.protein * 4, totals.fat * 9, totals.carbs * 4)
    val sum = energies.sum()
    if (!(sum > 0.0)) return null
    val raw = energies.map { it / sum * 100 }
    val floors = raw.map { it.toInt() }.toMutableList()
    // 切り捨てで足りない分を、端数の大きい順に1ずつ配る（合計を必ず100にする）
    val missing = (100 - floors.sum()).coerceAtLeast(0)
    raw.indices.sortedByDescending { raw[it] - floors[it] }.take(missing).forEach { floors[it] += 1 }
    return PfcBalance(floors[0], floors[1], floors[2])
}

/** ランニングタブ・ホームで使う、FitLog の記録と Google Health のランを合わせた履歴 */
data class RunHistory(
    /** すべてのラン（日付の新しい順）。集計・グラフ・週カレンダーはこれを使う */
    val records: List<RunningEntity> = emptyList(),
    /** Google Health にだけあるラン。キーは [records] に入れたときの ID（[GOOGLE_HEALTH_RUN_ID_PREFIX] 付き） */
    val fromGoogleHealth: Map<String, GoogleHealthExercise> = emptyMap(),
    /** FitLog の記録と同じランだと分かった Google Health のラン。キーは FitLog の記録の ID */
    val linked: Map<String, GoogleHealthExercise> = emptyMap(),
) {
    fun isFromGoogleHealth(record: RunningEntity): Boolean = record.id in fromGoogleHealth
}

/** Google Health のランを [RunningEntity] の形にしたときの ID の頭。Room の記録（UUID）とはぶつからない */
const val GOOGLE_HEALTH_RUN_ID_PREFIX = "googlehealth:"

/**
 * FitLog の記録と Google Health のランを合わせる。
 *
 * Fitbit Air は FitLog で GPS 計測したランも記録するので、そのまま足すと同じランが2回数えられる。
 * 同じ日の記録のうち、次のどちらかに当てはまるものは同じランとみなし、FitLog の記録（経路・メモがある）を残す。
 * - 時間が重なっている（FitLog の記録は保存した時刻＝走り終わった時刻と、走った分数から走っていた時間帯が分かる）
 * - 距離がほぼ同じ（差が 0.5km 以内か、長いほうの 15% 以内）
 *
 * 距離の無い Google Health の運動（距離を測らない機器の記録）は、距離の集計に使えないので入れない。
 */
fun runHistoryOf(local: List<RunningEntity>, googleHealth: List<GoogleHealthExercise>): RunHistory {
    val runs = googleHealth.filter { it.isRun && (it.distanceKm ?: 0.0) > 0.0 }
    val linked = mutableMapOf<String, GoogleHealthExercise>()
    val unmatched = mutableListOf<GoogleHealthExercise>()

    for (gh in runs.sortedBy { it.startAt }) {
        val candidates = local.filter { it.date == gh.date && it.id !in linked }
        val match = candidates.firstOrNull { overlaps(it, gh) }
            ?: candidates.filter { distanceClose(it.dist, gh.distanceKm!!) }
                .minByOrNull { abs(it.dist - gh.distanceKm!!) }
        if (match != null) linked[match.id] = gh else unmatched += gh
    }

    val fromGoogleHealth = unmatched.associateBy { GOOGLE_HEALTH_RUN_ID_PREFIX + it.id }
    val ghRecords = fromGoogleHealth.map { (id, gh) -> gh.toRunningEntity(id) }
    val records = (local + ghRecords).sortedWith(
        compareByDescending<RunningEntity> { it.date }
            .thenByDescending(nullsFirst<Instant>()) { record ->
                fromGoogleHealth[record.id]?.let { parseInstant(it.endAt) }
                    ?: record.createdAt?.let(::parseInstant)
            },
    )
    return RunHistory(records = records, fromGoogleHealth = fromGoogleHealth, linked = linked)
}

private fun GoogleHealthExercise.toRunningEntity(id: String) = RunningEntity(
    id = id,
    date = date,
    dist = distanceKm ?: 0.0,
    min = activeMinutes ?: durationMinutesOf(this),
    kcal = kcal?.roundToInt(),
    memo = null,
    createdAt = null,
)

private fun durationMinutesOf(gh: GoogleHealthExercise): Double? {
    val start = parseInstant(gh.startAt) ?: return null
    val end = parseInstant(gh.endAt) ?: return null
    val minutes = Duration.between(start, end).seconds / 60.0
    return minutes.takeIf { it > 0 }
}

/** 時間の重なりを見るときの余裕。保存した時刻と走り終わった時刻のずれを吸収する */
private val OVERLAP_TOLERANCE: Duration = Duration.ofMinutes(10)

private fun overlaps(local: RunningEntity, gh: GoogleHealthExercise): Boolean {
    val end = local.createdAt?.let(::parseInstant) ?: return false
    val minutes = local.min?.takeIf { it > 0 } ?: return false
    val start = end.minusSeconds((minutes * 60).toLong())
    val ghStart = parseInstant(gh.startAt) ?: return false
    val ghEnd = parseInstant(gh.endAt) ?: return false
    return start.minus(OVERLAP_TOLERANCE) < ghEnd && ghStart < end.plus(OVERLAP_TOLERANCE)
}

private fun distanceClose(a: Double, b: Double): Boolean =
    abs(a - b) <= max(0.5, max(a, b) * 0.15)

/** "2026-12-14T03:30:00Z" も "2026-12-14T12:30:00+09:00" も読む。読めなければ null */
internal fun parseInstant(text: String): Instant? =
    runCatching { OffsetDateTime.parse(text).toInstant() }.getOrNull()
        ?: runCatching { Instant.parse(text) }.getOrNull()
