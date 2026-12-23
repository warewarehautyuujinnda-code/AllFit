package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthMeal
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.WeightEntity
import java.time.LocalDate
import kotlin.math.roundToInt

/**
 * 記録から表示用の集計を作る処理。Android に依存しない素の Kotlin で書いてあるので、
 * 画面や ViewModel を持ち出さずにそのまま動かして確かめられる。
 *
 * date は yyyy-MM-dd 固定のため、文字列の辞書順がそのまま日付順になる。
 * 以下の並べ替えはすべてその前提に乗っている。
 */

/** ホームの当日サマリー（FR-06） */
data class HomeSummary(
    /** 直近の体重記録。1件もなければ null */
    val latestWeight: WeightEntity? = null,
    /** 当日の摂取カロリー（FitLog で手入力した食事 + Google Health の食事の合計） */
    val intakeKcal: Int = 0,
    /** 当日の食事のうち、FitLog で手入力したものの件数 */
    val manualMealCount: Int = 0,
    /** 当日の食事のうち、Google Health から取ったものの件数 */
    val googleHealthMealCount: Int = 0,
)

/** 体重推移グラフ（FR-07）に渡す、直近30件を古い順に並べたデータ */
data class WeightTrend(
    /** 古い→新しい順の体重。グラフは左から右に時間が進む */
    val points: List<WeightEntity> = emptyList(),
    /** [points] と同じ並びの、直近7日間の平均。期間より前の記録も使って計算する */
    val averages: List<Double> = emptyList(),
    /** 週あたりの増減(kg)。表示期間によらず直近4週間で見る。記録が足りなければ null */
    val weeklyPace: Double? = null,
) {
    /** 期間の増減(kg)。2件未満では増減が定義できないため null */
    val delta: Double?
        get() = if (points.size < 2) null else points.last().weight - points.first().weight

    companion object {
        const val MAX_POINTS = 30

        /**
         * 期間指定（[weightTrendOf]の period 版）での上限。期間は暦日数で区切るため
         * 件数が事前に読めず、長期間・高頻度で記録するユーザーでも Canvas の描画が
         * 重くならないよう安全弁として設ける
         */
        const val MAX_POINTS_FOR_PERIOD = 200
    }
}

/** 食事の合計（FR-10）。未入力の項目は合計に含めない */
data class MealTotals(
    val kcal: Int = 0,
    val protein: Double = 0.0,
    val fat: Double = 0.0,
    val carbs: Double = 0.0,
    /** FitLog で手入力した食事の件数 */
    val manualCount: Int = 0,
    /** Google Health から取った食事の件数 */
    val googleHealthCount: Int = 0,
)

/**
 * 当日サマリー（FR-06）を組み立てる。
 *
 * @param weights 日付降順の体重記録。先頭が最新体重になる
 * @param today 集計する日（yyyy-MM-dd）
 * @param googleHealthMeals ラズパイから取った Google Health の食事。手入力の食事と合わせて足す
 */
fun homeSummaryOf(
    weights: List<WeightEntity>,
    meals: List<MealEntity>,
    today: String,
    googleHealthMeals: List<GoogleHealthMeal> = emptyList(),
): HomeSummary {
    val totals = mealTotalsOf(meals, today, googleHealthMeals)
    return HomeSummary(
        latestWeight = weights.firstOrNull(),
        intakeKcal = totals.kcal,
        manualMealCount = totals.manualCount,
        googleHealthMealCount = totals.googleHealthCount,
    )
}

/**
 * 体重推移（FR-07）を組み立てる。
 * @param weights 日付降順の体重記録。直近30件を取ってから反転し、古い→新しい順にする
 */
fun weightTrendOf(weights: List<WeightEntity>): WeightTrend =
    WeightTrend(weights.take(WeightTrend.MAX_POINTS).reversed())

/**
 * 体重推移（FR-07）を表示期間で絞って組み立てる。
 * @param weights 日付降順の体重記録
 * @param period 表示期間。ALL は絞り込みなし（記録がある一番古い日から最新の日まで）
 * @param today 期間の下限日を決める基準日。呼び出し側は通常省略し、テストでのみ固定する
 */
fun weightTrendOf(
    weights: List<WeightEntity>,
    period: TrendPeriod,
    today: LocalDate = LocalDate.now(),
): WeightTrend {
    val cutoff = period.cutoffDate(today)?.toString()
    val inPeriod = if (cutoff == null) weights else weights.filter { it.date >= cutoff }
    // weights は新しい順なので、ここで古い→新しい順に直してから間引く
    val chronological = inPeriod.reversed()
    val points = downsampleEvenly(chronological, WeightTrend.MAX_POINTS_FOR_PERIOD)
    // 平均は間引く前の全記録から出す。表示する点だけで平均すると、期間の切り替えで値が変わってしまう
    val averages = weightAveragesByDate(weights)
    return WeightTrend(
        points = points,
        averages = points.map { averages[it.date] ?: it.weight },
        weeklyPace = weeklyWeightPace(weights),
    )
}

/**
 * 件数が上限を超えるとき、両端（一番古い記録・最新の記録）を必ず残したまま
 * 全体からほぼ均等な間隔で間引く。
 *
 * 単純に先頭 N 件で切り詰めると「全期間」を選んだときに一番古い記録が
 * 表示されなくなってしまう（新しい順の先頭 N 件＝直近 N 件のため）。
 * グラフは常に選んだ期間の始まりから終わりまでの形が見えるべきなので、
 * 間引く場合も端は落とさずインデックスを均等割りする。
 */
private fun <T> downsampleEvenly(items: List<T>, max: Int): List<T> {
    if (items.size <= max || max <= 1) return items
    val lastIndex = items.size - 1
    return (0 until max)
        .map { step -> items[(step * lastIndex.toDouble() / (max - 1)).roundToInt()] }
        .distinct()
}

/**
 * 指定日の食事の合計（FR-10）を求める。
 * FitLog で手入力した食事と、Google Health の食事（ラズパイの写し）を合わせて足す。
 * 未入力（null）の項目は合計に含めない。すべて未入力なら 0 になる。
 */
fun mealTotalsOf(
    meals: List<MealEntity>,
    date: String,
    googleHealthMeals: List<GoogleHealthMeal> = emptyList(),
): MealTotals {
    val ofDay = meals.filter { it.date == date }
    val ghOfDay = googleHealthMeals.filter { it.date == date }
    // Google Health のカロリーは小数で来るので、手入力と足してから丸める
    val kcal = ofDay.sumOf { (it.kcal ?: 0).toDouble() } + ghOfDay.sumOf { it.kcal ?: 0.0 }
    return MealTotals(
        kcal = kcal.roundToInt(),
        protein = ofDay.sumOf { it.p ?: 0.0 } + ghOfDay.sumOf { it.proteinG ?: 0.0 },
        fat = ofDay.sumOf { it.f ?: 0.0 } + ghOfDay.sumOf { it.fatG ?: 0.0 },
        carbs = ofDay.sumOf { it.c ?: 0.0 } + ghOfDay.sumOf { it.carbG ?: 0.0 },
        manualCount = ofDay.size,
        googleHealthCount = ghOfDay.size,
    )
}
