package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthMeal
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs
import kotlin.random.Random

/**
 * 「じぶん研究所」（FR-17）の計算。論文で言われていることが、本人の記録でも成り立つかを1つずつ確かめる。
 *
 * 1. 種目ごとに、その日の推定1RM が「前後の回の平均」より何%高いか低いかを出す（[performancesOf]）。
 *    前後の両側と比べるので、だんだん強くなっている分は打ち消され、その日の調子だけが残る。
 * 2. 条件（前日に走ったか など）で日を2つに分け、平均の差を見る。
 * 3. 分け方をでたらめに入れ替えても同じくらいの差が出るなら、偶然とみなす（並べ替え検定）。
 *    いくつもの条件を同時に調べると偶然の当たりが混ざるので、その分だけ基準を厳しくする（Holm 法）。
 *
 * 実験ではなく記録を見ているだけなので、差があっても「それが原因」とは言い切れない。画面にもそう出す。
 * Android に依存しない素の Kotlin なので、単体テスト（PersonalInsightsTest）でそのまま確かめられる。
 */

/** 調べる条件。[claim] は論文の要約で、[source] を実際に確かめて書いたもの */
enum class InsightFactor(
    val title: String,
    val claim: String,
    val source: String,
    val url: String,
    /** まだ比べられないときに、何をすれば分かるようになるか */
    val experiment: String,
) {
    REST(
        title = "同じ部位を休ませる日数",
        claim = "限界まで追い込むと、回復が最大24〜48時間ほど遅くなる",
        source = "Morán-Navarro ほか 2017（男性10人の実験）",
        url = "https://pubmed.ncbi.nlm.nih.gov/28965198/",
        experiment = "同じ部位の間隔を、いつもより1日長い週と短い週で試す",
    ),
    RUN_LEG(
        title = "前日のランと、脚の日",
        claim = "ランと筋トレの両立は、筋肉量と最大筋力の伸びをじゃましない（瞬発力は落ちることがある）",
        source = "Schumann ほか 2022（43研究のまとめ）",
        url = "https://pubmed.ncbi.nlm.nih.gov/34757594/",
        experiment = "脚の日を、ランの翌日と、そうでない日の両方でやってみる",
    ),
    RUN_UPPER(
        title = "前日のランと、脚以外の日",
        claim = "ランと筋トレの両立は、筋肉量と最大筋力の伸びをじゃましない（瞬発力は落ちることがある）",
        source = "Schumann ほか 2022（43研究のまとめ）",
        url = "https://pubmed.ncbi.nlm.nih.gov/34757594/",
        experiment = "上半身の日を、ランの翌日と、そうでない日の両方でやってみる",
    ),
    CARBS(
        title = "前日の炭水化物",
        claim = "食事をとっていて1部位10セットまでなら、炭水化物の量だけで筋トレの出来は変わりにくい",
        source = "Henselmans ほか 2022（49研究のまとめ）",
        url = "https://pubmed.ncbi.nlm.nih.gov/35215506/",
        experiment = "筋トレ前日の食事を、1日分まるごと記録する",
    ),
    TIME(
        title = "筋トレをする時間帯",
        claim = "力は夕方のほうが出やすいが、伸び方は朝でも夕方でもほぼ同じ",
        source = "Grgic ほか 2019（11研究のまとめ）",
        url = "https://doi.org/10.1080/07420528.2019.1567524",
        experiment = "いつもと2時間以上ずらした時間にやり、その日のうちに記録する",
    ),
    ORDER(
        title = "種目の順番",
        claim = "最初にやった種目のほうが筋力は伸びやすい。筋肉の大きさには差がない",
        source = "Nunes ほか 2021（11研究のまとめ）",
        url = "https://pubmed.ncbi.nlm.nih.gov/32077380/",
        experiment = "伸ばしたい種目を、1番目にやる日と後でやる日を作り、やった順に記録する",
    ),
}

enum class InsightVerdict(val glyph: String, val label: String) {
    LIKELY("◎", "あなたの傾向"),
    HINT("○", "気配あり"),
    NO_DIFFERENCE("–", "差は見えない"),
    NOT_ENOUGH("…", "記録をためている途中"),
}

/** 条件で分けた片方。[meanPct] は「前後の回の平均」との差（%）の平均 */
data class InsightGroup(val label: String, val count: Int, val meanPct: Double?)

data class InsightFinding(
    val factor: InsightFactor,
    val verdict: InsightVerdict,
    val a: InsightGroup,
    val b: InsightGroup,
    /** 2つに分けた境目（日数・g など）。分けるのに数値を使わない条件では null */
    val threshold: Double? = null,
    /** 足りない回数など、結論が出ていない理由 */
    val note: String? = null,
) {
    /** a が b より何%高いか。まだ比べられなければ null */
    val diffPct: Double?
        get() = if (a.meanPct != null && b.meanPct != null) a.meanPct - b.meanPct else null
}

/** 1種目1日分の調子。[deviationPct] は前後の回の平均より何%高いか */
data class ExercisePerformance(
    val date: LocalDate,
    val ex: String,
    val part: BodyPart?,
    val deviationPct: Double,
    /** その種目を登録した時刻。記録日と違う日に入力したものは、順番も時刻も当てにならないので null */
    val loggedAt: Instant?,
)

/** 片方の組に最低これだけの回数が無ければ、結論を出さない */
const val INSIGHT_MIN_GROUP = 8

/** これより小さい差は、重量の刻みに埋もれるので意味のある差とみなさない（%） */
private const val MIN_MEANINGFUL_PCT = 1.0
private const val PERMUTATIONS = 4_000

/** 前後それぞれ最大何回分と比べるか */
private const val NEIGHBOURS = 3
private const val MIN_NEIGHBOURS = 2

/** 前後の回がこれより離れていたら比べない（ブランクをはさむと強さが別物になる） */
private const val NEIGHBOUR_DAYS = 45L

/** 推定1RM は回数が多いほど当てにならないので、これより多い回数のセットは使わない */
private const val MAX_REPS_FOR_ESTIMATE = 15

/** 食事を1日分記録したとみなす下限(kcal)。これ未満の日は記録漏れとして使わない */
private const val MIN_LOGGED_KCAL = 1_000.0
private const val MAX_REST_DAYS = 14L

internal fun parseDate(text: String): LocalDate? = runCatching { LocalDate.parse(text) }.getOrNull()

/**
 * 記録から、種目・日ごとの調子を出す。
 *
 * 推定1RM は Epley 式。RPE の入った回が十分ある種目は、余力（10 − RPE）を回数に足した値で比べる。
 * 控えめにした日の軽い重量を「弱かった」と取り違えないため。RPE の有無が混ざると比べられないので、
 * 種目ごとにどちらか一方の計算にそろえる。
 */
fun performancesOf(
    records: List<StrengthRecordWithSets>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<ExercisePerformance> = records.groupBy { it.record.ex.trim() }.flatMap { (ex, ofExercise) ->
    val part = partOfExercise(ofExercise)
    val byDate = ofExercise.groupBy { it.record.date }
        .mapNotNull { (date, list) -> parseDate(date)?.let { it to list } }
        .sortedBy { it.first }
    val raw = byDate.mapNotNull { (date, list) -> bestEstimate(list, useRpe = false)?.let { Triple(date, list, it) } }
    val withRpe = byDate.mapNotNull { (date, list) -> bestEstimate(list, useRpe = true)?.let { Triple(date, list, it) } }
    val sessions = if (withRpe.size >= INSIGHT_MIN_GROUP && withRpe.size * 2 >= raw.size) withRpe else raw

    sessions.mapIndexedNotNull { i, (date, list, value) ->
        fun near(other: LocalDate) = abs(ChronoUnit.DAYS.between(date, other)) <= NEIGHBOUR_DAYS
        val before = sessions.subList(0, i).takeLast(NEIGHBOURS).filter { near(it.first) }
        val after = sessions.drop(i + 1).take(NEIGHBOURS).filter { near(it.first) }
        // 前後を同じ数にそろえる。片側だけだと、伸びている分がそのまま調子に見えてしまう
        val size = minOf(before.size, after.size)
        if (size < MIN_NEIGHBOURS) return@mapIndexedNotNull null
        val baseline = (before.takeLast(size) + after.take(size)).map { it.third }.average()
        ExercisePerformance(
            date = date,
            ex = ex,
            part = part,
            deviationPct = (value / baseline - 1.0) * 100.0,
            loggedAt = list.mapNotNull { r ->
                r.record.createdAt
                    ?.let { runCatching { Instant.parse(it) }.getOrNull() }
                    ?.takeIf { it.atZone(zone).toLocalDate() == date }
            }.minOrNull(),
        )
    }
}

private fun bestEstimate(records: List<StrengthRecordWithSets>, useRpe: Boolean): Double? =
    records.flatMap { it.sets }.mapNotNull { set ->
        val weight = set.weight?.takeIf { it > 0 } ?: return@mapNotNull null
        val reps = set.reps?.takeIf { it in 1..MAX_REPS_FOR_ESTIMATE } ?: return@mapNotNull null
        val reserve = if (useRpe) 10.0 - (set.rpe ?: return@mapNotNull null) else 0.0
        weight * (1.0 + (reps + reserve) / 30.0)
    }.maxOrNull()

/** 日ごとの炭水化物(g)。1日分を記録したとみなせる日だけを返す */
fun loggedCarbsByDate(meals: List<MealEntity>, googleHealthMeals: List<GoogleHealthMeal>): Map<LocalDate, Double> {
    val rows = meals.map { Triple(it.date, it.kcal?.toDouble(), it.c) } +
        googleHealthMeals.map { Triple(it.date, it.kcal, it.carbG) }
    return rows.groupBy { it.first }.mapNotNull { (date, ofDay) ->
        val day = parseDate(date) ?: return@mapNotNull null
        val carbs = ofDay.sumOf { it.third ?: 0.0 }
        if (ofDay.sumOf { it.second ?: 0.0 } < MIN_LOGGED_KCAL || carbs <= 0.0) null else day to carbs
    }.toMap()
}

/** 部位ごとの、トレーニングした日（古い順） */
private fun trainingDaysByPart(records: List<StrengthRecordWithSets>): Map<BodyPart, List<LocalDate>> =
    records.mapNotNull { r ->
        val part = bodyPartOf(r.record) ?: return@mapNotNull null
        parseDate(r.record.date)?.let { part to it }
    }.groupBy({ it.first }, { it.second }).mapValues { (_, days) -> days.distinct().sorted() }

/** 比べる前の材料。まだ [verdict][InsightVerdict] は決まっていない */
private class Comparison(
    val factor: InsightFactor,
    val labelA: String,
    val labelB: String,
    val a: List<Double>,
    val b: List<Double>,
    val threshold: Double? = null,
    /** 分けても条件がほとんど同じときの理由。null なら比べてよい */
    val blocked: String? = null,
)

/** すべての条件を調べる。並びは結論の強い順 */
fun personalInsightsOf(
    records: List<StrengthRecordWithSets>,
    runs: List<RunningEntity>,
    carbsByDate: Map<LocalDate, Double>,
    zone: ZoneId = ZoneId.systemDefault(),
): List<InsightFinding> {
    val performances = performancesOf(records, zone)
    val comparisons = listOf(
        restComparison(performances, trainingDaysByPart(records)),
        runComparison(InsightFactor.RUN_LEG, performances.filter { it.part == BodyPart.LEG }, runs),
        runComparison(InsightFactor.RUN_UPPER, performances.filter { it.part != BodyPart.LEG }, runs),
        carbsComparison(performances, carbsByDate),
        timeComparison(performances, zone),
        orderComparison(performances),
    )
    val pValues = comparisons.filter { it.isTestable() }
        .associate { it.factor to permutationPValue(it.a, it.b) }
    val adjusted = holmAdjust(pValues)
    return comparisons
        .map { findingOf(it, pValues[it.factor], adjusted[it.factor]) }
        .sortedBy { it.verdict.ordinal }
}

private fun Comparison.isTestable() =
    blocked == null && a.size >= INSIGHT_MIN_GROUP && b.size >= INSIGHT_MIN_GROUP

private fun findingOf(c: Comparison, p: Double?, adjusted: Double?): InsightFinding {
    val a = InsightGroup(c.labelA, c.a.size, c.a.averageOrNull())
    val b = InsightGroup(c.labelB, c.b.size, c.b.averageOrNull())
    if (p == null || adjusted == null) {
        val note = c.blocked ?: listOf(a, b).filter { it.count < INSIGHT_MIN_GROUP }
            .joinToString("、") { "「${it.label}」があと${INSIGHT_MIN_GROUP - it.count}回" } + "で比べられます"
        return InsightFinding(c.factor, InsightVerdict.NOT_ENOUGH, a, b, c.threshold, note)
    }
    val large = abs(c.a.average() - c.b.average()) >= MIN_MEANINGFUL_PCT
    val verdict = when {
        large && adjusted < 0.05 -> InsightVerdict.LIKELY
        large && p < 0.10 -> InsightVerdict.HINT
        else -> InsightVerdict.NO_DIFFERENCE
    }
    return InsightFinding(c.factor, verdict, a, b, c.threshold)
}

private fun restComparison(
    performances: List<ExercisePerformance>,
    daysByPart: Map<BodyPart, List<LocalDate>>,
): Comparison {
    val samples = performances.filter { it.part != null }.groupBy { it.date to it.part!! }
        .mapNotNull { (key, list) ->
            val (date, part) = key
            val previous = daysByPart[part].orEmpty().lastOrNull { it < date } ?: return@mapNotNull null
            val gap = ChronoUnit.DAYS.between(previous, date)
            if (gap > MAX_REST_DAYS) null else gap.toDouble() to list.map { it.deviationPct }.average()
        }
    return medianSplit(
        InsightFactor.REST, samples, minContrast = 1.0,
        labelHigh = { "前回から${formatAmount(it + 1)}日以上" }, labelLow = { "前回から${formatAmount(it)}日以内" },
        same = "休む日数がいつもほぼ同じなので、まだ比べられません",
    )
}

private fun runComparison(
    factor: InsightFactor,
    performances: List<ExercisePerformance>,
    runs: List<RunningEntity>,
): Comparison {
    val runDays = runs.mapNotNull { parseDate(it.date) }.toSet()
    val first = runDays.minOrNull()
    // ランを記録し始める前は、走っていないのか記録が無いのか分からないので使わない
    val days = if (first == null) emptyMap() else performances.filter { it.date > first }.groupBy { it.date }
    val (after, others) = days.entries.partition { it.key.minusDays(1) in runDays }
    fun values(entries: List<Map.Entry<LocalDate, List<ExercisePerformance>>>) =
        entries.map { e -> e.value.map { it.deviationPct }.average() }
    return Comparison(factor, "前日に走った", "前日は走っていない", values(after), values(others))
}

private fun carbsComparison(
    performances: List<ExercisePerformance>,
    carbsByDate: Map<LocalDate, Double>,
): Comparison {
    val samples = performances.groupBy { it.date }.mapNotNull { (date, list) ->
        carbsByDate[date.minusDays(1)]?.let { it to list.map { p -> p.deviationPct }.average() }
    }
    return medianSplit(
        InsightFactor.CARBS, samples, minContrast = 50.0,
        labelHigh = { "前日 ${formatGrouped(it)}g より多い" }, labelLow = { "前日 ${formatGrouped(it)}g 以下" },
        same = "炭水化物の量がいつもほぼ同じなので、まだ比べられません",
    )
}

private fun timeComparison(performances: List<ExercisePerformance>, zone: ZoneId): Comparison {
    val samples = performances.groupBy { it.date }.mapNotNull { (_, list) ->
        val at = list.mapNotNull { it.loggedAt }.minOrNull() ?: return@mapNotNull null
        val time = at.atZone(zone).toLocalTime()
        (time.hour * 60.0 + time.minute) to list.map { it.deviationPct }.average()
    }
    fun clock(minutes: Double) =
        String.format(Locale.US, "%d:%02d", minutes.toInt() / 60, minutes.toInt() % 60)
    return medianSplit(
        InsightFactor.TIME, samples, minContrast = 120.0,
        labelHigh = { "${clock(it)} より後" }, labelLow = { "${clock(it)} まで" },
        same = "時間帯がいつもほぼ同じなので、まだ比べられません",
    )
}

private fun orderComparison(performances: List<ExercisePerformance>): Comparison {
    val ranked = performances.groupBy { it.date }.values.flatMap { ofDay ->
        // 時刻の分からない種目や同じ時刻の種目があると、何番目か決められないのでその日は使わない
        val times = ofDay.mapNotNull { it.loggedAt }
        if (ofDay.size < 2 || times.distinct().size != ofDay.size) emptyList()
        else ofDay.sortedBy { it.loggedAt }.mapIndexed { i, p -> p to (i == 0) }
    }
    // いつも最初（またはいつも後）にやる種目は、順番を比べる材料にならない
    val both = ranked.groupBy { it.first.ex }.values
        .filter { list -> list.any { it.second } && list.any { !it.second } }.flatten()
    val (first, later) = both.partition { it.second }
    return Comparison(
        InsightFactor.ORDER, "その日の1種目目", "2種目目以降",
        first.map { it.first.deviationPct }, later.map { it.first.deviationPct },
    )
}

/** 本人の記録の真ん中（中央値）を境に2つに分ける。世間の基準ではなく、本人の普段と比べるため */
private fun medianSplit(
    factor: InsightFactor,
    samples: List<Pair<Double, Double>>,
    minContrast: Double,
    labelHigh: (Double) -> String,
    labelLow: (Double) -> String,
    same: String,
): Comparison {
    if (samples.isEmpty()) return Comparison(factor, "多い・長い・遅い", "少ない・短い・早い", emptyList(), emptyList())
    val sorted = samples.map { it.first }.sorted()
    val threshold = sorted[(sorted.size - 1) / 2]
    val (high, low) = samples.partition { it.first > threshold }
    val enough = samples.size >= INSIGHT_MIN_GROUP * 2
    val contrast = if (high.isEmpty()) 0.0 else high.map { it.first }.average() - low.map { it.first }.average()
    return Comparison(
        factor, labelHigh(threshold), labelLow(threshold),
        high.map { it.second }, low.map { it.second }, threshold,
        blocked = same.takeIf { enough && contrast < minContrast },
    )
}

private fun List<Double>.averageOrNull(): Double? = if (isEmpty()) null else average()

/** 組み分けをでたらめに入れ替えたとき、実際と同じかそれ以上の差が出る割合。乱数の種は固定（開くたびに結論を変えない） */
internal fun permutationPValue(a: List<Double>, b: List<Double>): Double {
    val pool = (a + b).toDoubleArray()
    val total = pool.sum()
    val observed = abs(a.average() - b.average())
    val random = Random(20261223)
    var extreme = 0
    repeat(PERMUTATIONS) {
        var sumA = 0.0
        for (i in a.indices) {
            val j = random.nextInt(i, pool.size)
            val picked = pool[j]
            pool[j] = pool[i]
            pool[i] = picked
            sumA += picked
        }
        if (abs(sumA / a.size - (total - sumA) / b.size) >= observed - 1e-9) extreme++
    }
    return (extreme + 1.0) / (PERMUTATIONS + 1.0)
}

/** 同時にいくつも調べた分だけ p 値を大きくする（Holm 法） */
internal fun <K> holmAdjust(pValues: Map<K, Double>): Map<K, Double> {
    var running = 0.0
    return pValues.entries.sortedBy { it.value }.mapIndexed { i, (key, p) ->
        running = maxOf(running, minOf(1.0, p * (pValues.size - i)))
        key to running
    }.toMap()
}

/** 次に試すと分かること。結論まであと少しの条件を1つだけ選ぶ */
fun nextExperimentOf(findings: List<InsightFinding>): InsightFinding? =
    findings.firstOrNull { it.verdict == InsightVerdict.HINT }
        ?: findings.filter { it.verdict == InsightVerdict.NOT_ENOUGH && it.a.count + it.b.count > 0 }
            .minByOrNull {
                (INSIGHT_MIN_GROUP - it.a.count).coerceAtLeast(0) + (INSIGHT_MIN_GROUP - it.b.count).coerceAtLeast(0)
            }

/** ホームに出す「今日のあなたの場合」。傾向か気配のある条件のうち、今日に当てはまるものだけを文にする */
fun todayInsightNotes(
    findings: List<InsightFinding>,
    records: List<StrengthRecordWithSets>,
    runs: List<RunningEntity>,
    carbsByDate: Map<LocalDate, Double>,
    today: LocalDate,
): List<String> = findings
    .filter { it.verdict == InsightVerdict.LIKELY || it.verdict == InsightVerdict.HINT }
    .mapNotNull { finding ->
        val diff = finding.diffPct ?: return@mapNotNull null
        val yesterday = today.minusDays(1)
        val size = "約${formatAmount(abs(diff))}%"
        val text = when (finding.factor) {
            InsightFactor.RUN_LEG, InsightFactor.RUN_UPPER -> {
                if (runs.none { parseDate(it.date) == yesterday }) return@mapNotNull null
                val target = if (finding.factor == InsightFactor.RUN_LEG) "脚の種目" else "脚以外の種目"
                "昨日走りました。ランの翌日、${target}は普段より$size${if (diff > 0) "高め" else "低め"}です"
            }
            InsightFactor.CARBS -> {
                val carbs = carbsByDate[yesterday] ?: return@mapNotNull null
                val high = carbs > (finding.threshold ?: return@mapNotNull null)
                val better = high == (diff > 0)
                "昨日の炭水化物は${formatGrouped(carbs)}g。" +
                    "このくらいの翌日は、そうでない日より$size${if (better) "高め" else "低め"}です"
            }
            InsightFactor.REST -> {
                val threshold = finding.threshold ?: return@mapNotNull null
                val parts = trainingDaysByPart(records).filter { (_, days) ->
                    val gap = ChronoUnit.DAYS.between(days.last(), today)
                    gap in 1..MAX_REST_DAYS && (gap > threshold) == (diff > 0)
                }.keys.sortedBy { it.ordinal }
                if (parts.isEmpty()) return@mapNotNull null
                val better = if (diff > 0) finding.a else finding.b
                "${parts.joinToString("・") { it.label }}は調子の出やすい間隔です（${better.label}のほうが${size}高め）"
            }
            // 今日これから決めることなので、当てはまるかどうかではなく選び方として出す
            InsightFactor.TIME ->
                "筋トレは「${(if (diff > 0) finding.a else finding.b).label}」のほうが${size}高めです"
            InsightFactor.ORDER ->
                if (diff > 0) "伸ばしたい種目は最初に。1種目目のほうが${size}高めです"
                else "2種目目以降のほうが${size}高めです。軽い種目から入るのが合っています"
        }
        "${finding.verdict.glyph} ${finding.verdict.label}: $text"
    }
