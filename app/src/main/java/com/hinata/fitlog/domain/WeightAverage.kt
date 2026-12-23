package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.WeightEntity
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 平均をとる日数（その日を含む暦日） */
const val WEIGHT_AVERAGE_DAYS = 7L

/** 週あたりの増減を見る期間。最新の記録からさかのぼる */
private const val PACE_WINDOW_DAYS = 28L

/** これより記録した日が少ない・期間が短いと、日々の上下に振り回されるのでペースを出さない */
private const val PACE_MIN_DAYS = 4
private const val PACE_MIN_SPAN_DAYS = 14L

/** 同じ日に何度量っても1日1つに数える。何度も量った日だけ重く効かないようにするため */
private fun dailyWeights(weights: List<WeightEntity>): List<Pair<LocalDate, Double>> = weights
    .groupBy { it.date }
    .mapNotNull { (date, ofDay) ->
        runCatching { LocalDate.parse(date) }.getOrNull()?.let { it to ofDay.map { w -> w.weight }.average() }
    }
    .sortedBy { it.first }

/**
 * 記録のある日ごとの、直近7日間（その日を含む）の平均体重。キーは yyyy-MM-dd。
 * 記録の無い日は飛ばし、ある日だけで平均する。
 */
fun weightAveragesByDate(weights: List<WeightEntity>): Map<String, Double> {
    val days = dailyWeights(weights)
    var from = 0
    return days.mapIndexed { index, (date, _) ->
        while (days[from].first <= date.minusDays(WEIGHT_AVERAGE_DAYS)) from++
        date.toString() to days.subList(from, index + 1).map { it.second }.average()
    }.toMap()
}

/**
 * 週あたりの増減(kg)。最新の記録から4週間分に直線を当てはめた傾き。
 * 最初と最後の2点だけの差と違い、1日だけの上下に左右されにくい。記録が足りなければ null。
 */
fun weeklyWeightPace(weights: List<WeightEntity>): Double? {
    val all = dailyWeights(weights)
    val last = all.lastOrNull()?.first ?: return null
    val days = all.filter { it.first > last.minusDays(PACE_WINDOW_DAYS) }
    if (days.size < PACE_MIN_DAYS) return null
    val x = days.map { ChronoUnit.DAYS.between(days.first().first, it.first).toDouble() }
    if (x.last() < PACE_MIN_SPAN_DAYS) return null
    val meanX = x.average()
    val meanY = days.map { it.second }.average()
    val slope = x.indices.sumOf { (x[it] - meanX) * (days[it].second - meanY) } /
        x.sumOf { (it - meanX) * (it - meanX) }
    return slope * 7
}
