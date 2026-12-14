package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthExercise
import com.hinata.fitlog.data.GoogleHealthMeal
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.WeightEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleHealthMergeTest {

    private val today = "2026-12-14"

    private fun ghMeal(
        id: String,
        date: String = today,
        time: String = "12:00",
        kcal: Double? = null,
        p: Double? = null,
        f: Double? = null,
        c: Double? = null,
    ) = GoogleHealthMeal(
        id = id, eatenAt = "${date}T$time:00+09:00", date = date,
        kcal = kcal, proteinG = p, fatG = f, carbG = c,
    )

    private fun ghRun(
        id: String,
        date: String,
        start: String,
        end: String,
        km: Double?,
        type: String = "RUNNING",
        minutes: Double? = null,
    ) = GoogleHealthExercise(
        id = id,
        startAt = "${date}T$start:00+09:00",
        endAt = "${date}T$end:00+09:00",
        date = date,
        type = type,
        distanceKm = km,
        activeMinutes = minutes,
    )

    // ---- 食事 ----

    @Test
    fun `今日の合計は手入力とGoogleHealthの食事を足したもの`() {
        val meals = listOf(
            MealEntity(date = today, name = "おにぎり", kcal = 200, p = 4.0, c = 40.0),
            MealEntity(date = "2026-12-13", name = "昨日", kcal = 999),
        )
        val gh = listOf(
            ghMeal("a", kcal = 750.4, p = 20.1, f = 25.0, c = 100.0),
            ghMeal("b", kcal = 99.7),
            ghMeal("c", date = "2026-12-13", kcal = 500.0),
        )
        val totals = mealTotalsOf(meals, today, gh)
        assertEquals(1050, totals.kcal) // 200 + 750.4 + 99.7 = 1050.1
        assertEquals(24.1, totals.protein, 1e-9)
        assertEquals(25.0, totals.fat, 1e-9)
        assertEquals(140.0, totals.carbs, 1e-9)
        assertEquals(1, totals.manualCount)
        assertEquals(2, totals.googleHealthCount)
    }

    @Test
    fun `ホームの摂取カロリーにGoogleHealthの食事が入る`() {
        val weights = listOf(WeightEntity(date = today, weight = 70.0))
        val summary = homeSummaryOf(weights, emptyList(), today, listOf(ghMeal("a", kcal = 650.0)))
        assertEquals(650, summary.intakeKcal)
        assertEquals(0, summary.manualMealCount)
        assertEquals(1, summary.googleHealthMealCount)
    }

    @Test
    fun `GoogleHealthを渡さなければ今までどおり手入力だけ`() {
        val meals = listOf(MealEntity(date = today, name = "x", kcal = 300))
        assertEquals(300, homeSummaryOf(emptyList(), meals, today).intakeKcal)
        assertEquals(300, mealTotalsOf(meals, today).kcal)
    }

    @Test
    fun `どこから来た食事かの一言`() {
        assertEquals("Google Health 3件・手入力 1件", mealSourceLabel(1, 3))
        assertEquals("Google Health 2件", mealSourceLabel(0, 2))
        assertEquals("手入力 1件", mealSourceLabel(1, 0))
        assertEquals("今日の食事はまだありません", mealSourceLabel(0, 0))
    }

    @Test
    fun `PFCバランスはエネルギーの割合で、合計がちょうど100になる`() {
        // P 100g=400kcal, F 44.4g≈400kcal, C 100g=400kcal → ほぼ3等分。丸めても100
        val even = pfcBalanceOf(MealTotals(protein = 100.0, fat = 400.0 / 9, carbs = 100.0))!!
        assertEquals(100, even.proteinPct + even.fatPct + even.carbsPct)

        // P 75g=300, F 50g=450, C 187.5g=750 → 20% / 30% / 50%
        val typical = pfcBalanceOf(MealTotals(protein = 75.0, fat = 50.0, carbs = 187.5))!!
        assertEquals(PfcBalance(20, 30, 50), typical)
    }

    @Test
    fun `PFCが入っていなければバランスは出さない`() {
        assertNull(pfcBalanceOf(MealTotals(kcal = 500)))
    }

    @Test
    fun `食事の一覧は新しい日が上で、同じ日の中は時刻の新しい順に手入力とGoogleHealthが並ぶ`() {
        val manualLunch = MealEntity(id = "m1", date = today, name = "手入力", createdAt = "2026-12-14T04:00:00Z") // 13:00 JST
        val manualOld = MealEntity(id = "m0", date = today, name = "日時なし", createdAt = null)
        val yesterday = MealEntity(id = "m2", date = "2026-12-13", name = "昨日", createdAt = "2026-12-13T12:00:00Z")
        val ghBreakfast = ghMeal("b", time = "07:00")
        val ghDinner = ghMeal("d", time = "19:00")

        val list = mealListOf(listOf(manualOld, manualLunch, yesterday), listOf(ghBreakfast, ghDinner))
        assertEquals(
            listOf("googlehealth:d", "fitlog:m1", "googlehealth:b", "fitlog:m0", "fitlog:m2"),
            list.map { it.key },
        )
    }

    // ---- ラン ----

    @Test
    fun `GoogleHealthにだけあるランは一覧と集計に入り、FitLogの記録と見分けられる`() {
        val local = listOf(RunningEntity(id = "L1", date = "2026-12-10", dist = 5.0, min = 30.0))
        val gh = listOf(ghRun("g1", "2026-12-13", "07:00", "07:30", km = 6.0, minutes = 29.5))

        val history = runHistoryOf(local, gh)
        assertEquals(listOf("googlehealth:g1", "L1"), history.records.map { it.id })
        val fromGh = history.records.first()
        assertTrue(history.isFromGoogleHealth(fromGh))
        assertFalse(history.isFromGoogleHealth(history.records.last()))
        assertEquals(6.0, fromGh.dist, 1e-9)
        assertEquals(29.5, fromGh.min!!, 1e-9)
        assertEquals(11.0, runningDistanceOf(history.records, "2026-12-08"), 1e-9)
    }

    @Test
    fun `GPS計測した同じランは時間の重なりで1回として数える`() {
        // 7:31 に保存した 30 分のラン（7:01〜7:31）と、Fitbit Air の 7:00〜7:30 のラン。距離は少しずれている
        val local = listOf(
            RunningEntity(id = "L1", date = "2026-12-13", dist = 4.2, min = 30.0, createdAt = "2026-12-12T22:31:00Z"),
        )
        val gh = listOf(ghRun("g1", "2026-12-13", "07:00", "07:30", km = 5.3))

        val history = runHistoryOf(local, gh)
        assertEquals(listOf("L1"), history.records.map { it.id })
        assertEquals("g1", history.linked["L1"]?.id)
        assertTrue(history.fromGoogleHealth.isEmpty())
    }

    @Test
    fun `時刻の分からない手入力の記録は同じ日・ほぼ同じ距離なら同じランとみなす`() {
        val local = listOf(RunningEntity(id = "L1", date = "2026-12-13", dist = 5.0, min = 30.0))
        val gh = listOf(ghRun("g1", "2026-12-13", "07:00", "07:30", km = 5.3))
        val history = runHistoryOf(local, gh)
        assertEquals(listOf("L1"), history.records.map { it.id })
        assertEquals("g1", history.linked["L1"]?.id)
    }

    @Test
    fun `同じ日でも時間も距離も違うランは別のランとして数える`() {
        // 朝 FitLog で 3km、夜 Fitbit Air で 10km
        val local = listOf(
            RunningEntity(id = "L1", date = "2026-12-13", dist = 3.0, min = 18.0, createdAt = "2026-12-12T22:20:00Z"),
        )
        val gh = listOf(ghRun("g1", "2026-12-13", "19:00", "20:00", km = 10.0))
        val history = runHistoryOf(local, gh)
        assertEquals(2, history.records.size)
        assertTrue(history.linked.isEmpty())
        assertEquals(13.0, history.records.sumOf { it.dist }, 1e-9)
    }

    @Test
    fun `1つのFitLogの記録には1つのGoogleHealthのランだけを結びつける`() {
        val local = listOf(RunningEntity(id = "L1", date = "2026-12-13", dist = 5.0))
        val gh = listOf(
            ghRun("g1", "2026-12-13", "07:00", "07:30", km = 5.1),
            ghRun("g2", "2026-12-13", "18:00", "18:30", km = 5.0),
        )
        val history = runHistoryOf(local, gh)
        assertEquals(1, history.linked.size)
        assertEquals(2, history.records.size)
    }

    @Test
    fun `ラン以外の運動と距離の無い運動は入れない`() {
        val gh = listOf(
            ghRun("w", "2026-12-13", "07:00", "07:30", km = 3.0, type = "WALKING"),
            ghRun("n", "2026-12-13", "08:00", "08:30", km = null),
            ghRun("t", "2026-12-13", "09:00", "09:30", km = 4.0, type = "TREADMILL_RUNNING"),
        )
        val history = runHistoryOf(emptyList(), gh)
        assertEquals(listOf("googlehealth:t"), history.records.map { it.id })
    }

    @Test
    fun `時間が無ければ始めた時刻と終えた時刻から分数を出す`() {
        val gh = listOf(ghRun("g1", "2026-12-13", "07:00", "07:45", km = 7.5))
        assertEquals(45.0, runHistoryOf(emptyList(), gh).records.single().min!!, 1e-9)
    }
}
