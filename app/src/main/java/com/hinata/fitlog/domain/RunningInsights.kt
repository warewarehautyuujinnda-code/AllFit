package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthExercise
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * 「ラン研究所」（FR-19）の計算。走力の変化・今日の上限・脚トレの影響を、端末にある記録だけから出す。
 *
 * 走力は「同じ心拍に換算したペース」で比べる。「心拍1拍で進む距離」は使わない。
 * 体力が同じでも、強く走った日ほど1拍あたりの距離が伸び、走力が上がったように見えてしまうため。
 *
 * 記録を見比べているだけなので、差があっても原因とは言い切れない（気温やコースでも変わる）。画面にもそう出す。
 * Android に依存しない素の Kotlin なので、単体テスト（RunningInsightsTest）でそのまま確かめられる。
 */

/** 心拍とペースを比べられるラン1回。距離・時間・心拍はすべて同じ機器（Google Health）の値 */
data class HeartRateRun(
    val date: LocalDate,
    val startAt: Instant,
    val speedKmh: Double,
    val avgHr: Int,
)

enum class RunningMeterStatus {
    /** 心拍付きのランが1回も無い */
    NO_HEART_RATE,

    /** どちらかの期間の回数が足りない */
    NOT_ENOUGH,

    /** 2つの期間で走る強さ（心拍）が違いすぎて、換算しても比べられない */
    DIFFERENT_EFFORT,
    UP,
    DOWN,

    /** 偶然で説明できる差しか無い */
    UNCLEAR,
}

/** 4週間分。[paceSecondsPerKm] は基準の心拍に換算したペースで、比べられないうちは null */
data class MeterWindow(val count: Int, val paceSecondsPerKm: Double?)

data class RunningMeter(
    val status: RunningMeterStatus,
    /** 何拍のときのペースに換算したか。2つの期間にランが無ければ null */
    val referenceHr: Int?,
    val recent: MeterWindow,
    val previous: MeterWindow,
)

/** 1つの期間に最低これだけの回数が無ければ比べない */
const val METER_MIN_RUNS = 4

/** 速さ0に当たる心拍の仮の値。本人の値は分からないので決め打ち */
private const val ZERO_SPEED_HR = 80.0

/** これより低い平均心拍は、心拍計の読み違いとみなす。[ZERO_SPEED_HR] に近いと換算が異常な値になる */
private const val MIN_PLAUSIBLE_HR = 100
private const val MIN_RUN_MINUTES = 15.0
private const val MIN_MOVING_RATIO = 0.9
private const val MAX_HR_FROM_REFERENCE = 15.0

private const val METER_DAYS = 28L
private const val MAX_EFFORT_GAP_BPM = 5.0
private const val METER_MIN_CHANGE = 0.02

/** 心拍とペースを比べられるランだけを、古い順に返す */
fun heartRateRunsOf(history: RunHistory): List<HeartRateRun> =
    (history.fromGoogleHealth.values + history.linked.values)
        .mapNotNull { it.toHeartRateRun() }
        .sortedBy { it.startAt }

private fun GoogleHealthExercise.toHeartRateRun(): HeartRateRun? {
    if ("TREADMILL" in type.uppercase(Locale.ROOT)) return null
    val hr = avgHr?.takeIf { it >= MIN_PLAUSIBLE_HR } ?: return null
    val km = distanceKm?.takeIf { it.isFinite() && it > 0.0 } ?: return null
    val minutes = activeMinutes?.takeIf { it.isFinite() && it >= MIN_RUN_MINUTES } ?: return null
    val day = parseDate(date) ?: return null
    val start = parseInstant(startAt) ?: return null
    val end = parseInstant(endAt) ?: return null
    val elapsed = Duration.between(start, end).seconds / 60.0
    // 休みが多いと、平均心拍とペースが別の時間を指してしまう
    if (elapsed <= 0.0 || minutes / elapsed < MIN_MOVING_RATIO) return null
    return HeartRateRun(day, start, km / minutes * 60.0, hr)
}

/** [referenceHr] で走ったとしたときの速さ(km/h) */
internal fun adjustedSpeed(run: HeartRateRun, referenceHr: Double): Double =
    run.speedKmh * (referenceHr - ZERO_SPEED_HR) / (run.avgHr - ZERO_SPEED_HR)

private fun median(values: List<Int>): Double {
    val sorted = values.sorted()
    val middle = sorted.size / 2
    return if (sorted.size % 2 == 1) sorted[middle].toDouble() else (sorted[middle - 1] + sorted[middle]) / 2.0
}

/** 心拍が基準から離れすぎたランを除く。離れるほど、仮に置いた [ZERO_SPEED_HR] のずれが効いてしまう */
private fun List<HeartRateRun>.nearReference(referenceHr: Double) =
    filter { abs(it.avgHr - referenceHr) <= MAX_HR_FROM_REFERENCE }

/** 直近4週（今日を含む28日）とその前の4週で、同じ心拍でのペースを比べる */
fun runningMeterOf(runs: List<HeartRateRun>, today: LocalDate): RunningMeter {
    fun result(status: RunningMeterStatus, hr: Double?, recent: MeterWindow, previous: MeterWindow) =
        RunningMeter(status, hr?.roundToInt(), recent, previous)

    val none = MeterWindow(0, null)
    if (runs.isEmpty()) return result(RunningMeterStatus.NO_HEART_RATE, null, none, none)
    fun daysAgo(run: HeartRateRun) = ChronoUnit.DAYS.between(run.date, today)
    val inRange = runs.filter { daysAgo(it) in 0 until METER_DAYS * 2 }
    if (inRange.isEmpty()) return result(RunningMeterStatus.NOT_ENOUGH, null, none, none)

    val reference = median(inRange.map { it.avgHr })
    val (recent, previous) = inRange.nearReference(reference).partition { daysAgo(it) < METER_DAYS }
    val recentCount = MeterWindow(recent.size, null)
    val previousCount = MeterWindow(previous.size, null)
    if (recent.size < METER_MIN_RUNS || previous.size < METER_MIN_RUNS) {
        return result(RunningMeterStatus.NOT_ENOUGH, reference, recentCount, previousCount)
    }
    if (abs(recent.map { it.avgHr }.average() - previous.map { it.avgHr }.average()) > MAX_EFFORT_GAP_BPM) {
        return result(RunningMeterStatus.DIFFERENT_EFFORT, reference, recentCount, previousCount)
    }

    val recentSpeeds = recent.map { adjustedSpeed(it, reference) }
    val previousSpeeds = previous.map { adjustedSpeed(it, reference) }
    val change = recentSpeeds.average() / previousSpeeds.average() - 1.0
    val changed = abs(change) >= METER_MIN_CHANGE && permutationPValue(recentSpeeds, previousSpeeds) < 0.05
    return result(
        when {
            !changed -> RunningMeterStatus.UNCLEAR
            change > 0 -> RunningMeterStatus.UP
            else -> RunningMeterStatus.DOWN
        },
        reference,
        MeterWindow(recent.size, 3600.0 / recentSpeeds.average()),
        MeterWindow(previous.size, 3600.0 / previousSpeeds.average()),
    )
}

/**
 * 今日1回に走る距離の目安。
 * [runCount] は昨日までの30日間の回数。[longestKm]・[limitKm] は回数が足りなければ null。
 * [todayKm] は今日すでに走ったうちの、1回の最長（合計ではない）
 */
data class TodayLimit(
    val runCount: Int,
    val longestKm: Double?,
    val limitKm: Double?,
    val todayKm: Double?,
) {
    /** 表示用に切り捨てた [limitKm] ではなく、切り捨てる前の値と比べる。論文の「10%を超えた」に合わせるため */
    val exceeded: Boolean
        get() = longestKm != null && todayKm != null && todayKm > longestKm * LIMIT_RATIO + 1e-6
}

/** 30日間に最低これだけ走っていなければ、上限を出さない */
const val LIMIT_MIN_RUNS = 3
private const val LIMIT_DAYS = 30L
private const val LIMIT_RATIO = 1.1

/** 昨日までの30日間で、1回に走った最長の距離 + 10%。0.1km未満は切り捨てる */
fun todayLimitOf(records: List<RunningEntity>, today: LocalDate): TodayLimit {
    val runs = records.mapNotNull { record ->
        val km = record.dist.takeIf { it.isFinite() && it > 0.0 } ?: return@mapNotNull null
        parseDate(record.date)?.let { ChronoUnit.DAYS.between(it, today) to km }
    }
    val past = runs.filter { (daysAgo, _) -> daysAgo in 1..LIMIT_DAYS }.map { it.second }
    val longest = past.maxOrNull()?.takeIf { past.size >= LIMIT_MIN_RUNS }
    return TodayLimit(
        runCount = past.size,
        longestKm = longest,
        // わずかに足すのは、6.0 × 1.1 のような計算の誤差で1つ下に切り捨てないため
        limitKm = longest?.let { floor(it * LIMIT_RATIO * 10 + 1e-6) / 10 },
        todayKm = runs.filter { it.first == 0L }.maxOfOrNull { it.second },
    )
}

/**
 * 脚トレのあとのランが重くなるか。[after] は脚トレの1〜2日後、[others] はそれ以外の日。
 * [InsightGroup.meanPct] は、同じ心拍に換算した速さが前後の回の平均より何%速いか
 */
data class LegRunFinding(
    val verdict: InsightVerdict,
    val after: InsightGroup,
    val others: InsightGroup,
    /** 足りない回数。比べられるときは null */
    val note: String?,
) {
    /** 差の向きを言葉にしたもの。傾向か気配のあるときだけ */
    val summary: String?
        get() {
            if (verdict != InsightVerdict.LIKELY && verdict != InsightVerdict.HINT) return null
            val diff = (after.meanPct ?: return null) - (others.meanPct ?: return null)
            return "${after.label}は、${others.label}より約${formatAmount(abs(diff))}%${if (diff < 0) "遅い" else "速い"}"
        }
}

private const val RUN_NEIGHBOURS = 3
private const val RUN_MIN_NEIGHBOURS = 2
private const val RUN_NEIGHBOUR_DAYS = 45L
private const val LEG_AFTER_DAYS = 2L
private const val LEG_MIN_DIFF_PCT = 1.5

/** 日ごとに、換算した速さが前後の回の平均より何%速いか。前後の回が足りない日は入れない */
private fun runDeviationsOf(runs: List<HeartRateRun>): List<Pair<LocalDate, Double>> {
    if (runs.isEmpty()) return emptyList()
    val reference = median(runs.map { it.avgHr })
    val days = runs.nearReference(reference).groupBy { it.date }.toSortedMap()
        .map { (date, ofDay) -> date to ofDay.map { adjustedSpeed(it, reference) }.average() }
    return days.mapIndexedNotNull { i, (date, speed) ->
        fun near(other: LocalDate) = abs(ChronoUnit.DAYS.between(date, other)) <= RUN_NEIGHBOUR_DAYS
        val before = days.subList(0, i).takeLast(RUN_NEIGHBOURS).filter { near(it.first) }
        val after = days.drop(i + 1).take(RUN_NEIGHBOURS).filter { near(it.first) }
        // 前後を同じ数にそろえる。片側だけだと、走力が伸びている分がそのまま調子に見えてしまう
        val size = minOf(before.size, after.size)
        if (size < RUN_MIN_NEIGHBOURS) return@mapIndexedNotNull null
        val baseline = (before.takeLast(size) + after.take(size)).map { it.second }.average()
        date to (speed / baseline - 1.0) * 100.0
    }
}

/** 脚トレの1〜2日後のランを、それ以外の日のランと比べる */
fun legRunFindingOf(runs: List<HeartRateRun>, strength: List<StrengthRecordWithSets>): LegRunFinding {
    val legDays = strength.filter { bodyPartOf(it.record) == BodyPart.LEG }
        .mapNotNull { parseDate(it.record.date) }.toSet()
    val firstLegDay = legDays.minOrNull()
    val (after, others) = runDeviationsOf(runs)
        // 脚トレを記録し始める前は、していないのか記録が無いのか分からないので使わない。
        // 脚トレと同じ日のランは、どちらが先か分からないので使わない
        .filter { (date, _) -> firstLegDay != null && date > firstLegDay && date !in legDays }
        .partition { (date, _) -> (1..LEG_AFTER_DAYS).any { date.minusDays(it) in legDays } }
        .let { (a, b) -> a.map { it.second } to b.map { it.second } }

    val enough = after.size >= INSIGHT_MIN_GROUP && others.size >= INSIGHT_MIN_GROUP
    fun group(label: String, values: List<Double>) =
        InsightGroup(label, values.size, if (enough) values.average() else null)
    val a = group("脚トレの1〜2日後", after)
    val b = group("それ以外", others)
    if (!enough) {
        val note = listOf(a, b).filter { it.count < INSIGHT_MIN_GROUP }
            .joinToString("、") { "「${it.label}」があと${INSIGHT_MIN_GROUP - it.count}回" } + "で比べられます"
        return LegRunFinding(InsightVerdict.NOT_ENOUGH, a, b, note)
    }
    // 今は条件が1つなので補正しても値は同じ。条件を足したら、ここに一緒に入れて基準を厳しくする
    val p = permutationPValue(after, others)
    val adjusted = holmAdjust(mapOf("leg" to p)).getValue("leg")
    val large = abs(after.average() - others.average()) >= LEG_MIN_DIFF_PCT
    val verdict = when {
        large && adjusted < 0.05 -> InsightVerdict.LIKELY
        large && p < 0.10 -> InsightVerdict.HINT
        else -> InsightVerdict.NO_DIFFERENCE
    }
    return LegRunFinding(verdict, a, b, note = null)
}

data class RunningInsights(val meter: RunningMeter, val limit: TodayLimit, val leg: LegRunFinding)

/** ラン研究所の画面に出すものをまとめて計算する */
fun runningInsightsOf(
    history: RunHistory,
    strength: List<StrengthRecordWithSets>,
    today: LocalDate,
): RunningInsights {
    val runs = heartRateRunsOf(history)
    return RunningInsights(
        meter = runningMeterOf(runs, today),
        limit = todayLimitOf(history.records, today),
        leg = legRunFindingOf(runs, strength),
    )
}
