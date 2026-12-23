package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthExercise
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.StrengthEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset
import kotlin.math.exp
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** ラン研究所(FR-19)。条件の違いや偶然を、走力の変化や本人の傾向と取り違えないか */
class RunningInsightsTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun ghRun(
        date: LocalDate,
        km: Double = 5.0,
        minutes: Double = 30.0,
        hr: Int? = 150,
        type: String = "RUNNING",
        elapsed: Double = minutes,
    ): GoogleHealthExercise {
        val start = date.atTime(7, 0).atOffset(ZoneOffset.ofHours(9))
        return GoogleHealthExercise(
            id = "gh-$date",
            startAt = start.toString(),
            endAt = start.plusSeconds((elapsed * 60).toLong()).toString(),
            date = date.toString(),
            type = type,
            distanceKm = km,
            activeMinutes = minutes,
            avgHr = hr,
        )
    }

    private fun history(vararg runs: GoogleHealthExercise) = runHistoryOf(emptyList(), runs.toList())

    private fun hrRun(date: LocalDate, speed: Double, hr: Int = 150) =
        HeartRateRun(date, date.atTime(LocalTime.of(7, 0)).toInstant(ZoneOffset.ofHours(9)), speed, hr)

    // ---- 使えるラン ----

    @Test
    fun `15分ちょうどは使い14分は使わない`() {
        assertEquals(1, heartRateRunsOf(history(ghRun(today, km = 2.5, minutes = 15.0))).size)
        assertEquals(0, heartRateRunsOf(history(ghRun(today, km = 2.5, minutes = 14.0))).size)
    }

    @Test
    fun `休みが1割までなら使いそれより多ければ使わない`() {
        assertEquals(1, heartRateRunsOf(history(ghRun(today, minutes = 27.0, elapsed = 30.0))).size)
        assertEquals(0, heartRateRunsOf(history(ghRun(today, minutes = 26.0, elapsed = 30.0))).size)
    }

    @Test
    fun `トレッドミルは使わない`() {
        assertEquals(0, heartRateRunsOf(history(ghRun(today, type = "TREADMILL_RUNNING"))).size)
    }

    @Test
    fun `心拍が無いか100未満のランは使わない`() {
        assertEquals(0, heartRateRunsOf(history(ghRun(today, hr = null))).size)
        assertEquals(0, heartRateRunsOf(history(ghRun(today, hr = 82))).size)
        assertEquals(1, heartRateRunsOf(history(ghRun(today, hr = 100))).size)
    }

    @Test
    fun `時刻が読めないランだけ除いて残りは使う`() {
        val broken = ghRun(today).copy(id = "broken", startAt = "?")
        assertEquals(1, heartRateRunsOf(history(broken, ghRun(today.minusDays(1)))).size)
    }

    @Test
    fun `FitLogと重なったランはGoogleHealthの値で1回だけ使う`() {
        val local = RunningEntity(id = "local", date = today.toString(), dist = 5.2, min = 31.0)
        val runs = heartRateRunsOf(runHistoryOf(listOf(local), listOf(ghRun(today))))
        assertEquals(1, runs.size)
        assertEquals(10.0, runs.single().speedKmh, 1e-9)
    }

    // ---- 換算 ----

    @Test
    fun `基準と同じ心拍なら速さは変わらない`() {
        assertEquals(10.0, adjustedSpeed(hrRun(today, 10.0, 150), 150.0), 1e-9)
    }

    @Test
    fun `心拍が高かったランは遅く換算する`() {
        assertEquals(8.75, adjustedSpeed(hrRun(today, 10.0, 160), 150.0), 1e-9)
    }

    // ---- 走力メーター ----

    /** 期間の中に4日おきで [count] 回。速さは ±1% で交互にばらつかせる */
    private fun window(lastDay: LocalDate, count: Int, speed: Double, hr: Int = 150) = (0 until count).map {
        hrRun(lastDay.minusDays(it * 4L), speed * if (it % 2 == 0) 1.01 else 0.99, hr)
    }

    private fun meter(
        previousSpeed: Double = 9.0,
        recentSpeed: Double = 9.0,
        previousHr: Int = 150,
        recentHr: Int = 150,
        recentCount: Int = 6,
    ) = runningMeterOf(
        window(today.minusDays(28), 6, previousSpeed, previousHr) + window(today, recentCount, recentSpeed, recentHr),
        today,
    )

    @Test
    fun `心拍付きのランが無ければその旨を出す`() {
        assertEquals(RunningMeterStatus.NO_HEART_RATE, runningMeterOf(emptyList(), today).status)
    }

    @Test
    fun `片方が3回なら結論もペースも出さない`() {
        val result = meter(recentSpeed = 11.0, recentCount = 3)
        assertEquals(RunningMeterStatus.NOT_ENOUGH, result.status)
        assertEquals(3, result.recent.count)
        assertNull(result.recent.paceSecondsPerKm)
        assertNull(result.previous.paceSecondsPerKm)
        assertNotEquals(RunningMeterStatus.NOT_ENOUGH, meter(recentCount = 4).status)
    }

    @Test
    fun `28日前のランは前の期間に入る`() {
        fun counts(daysAgo: Long) =
            runningMeterOf(listOf(hrRun(today.minusDays(daysAgo), 9.0)), today).let { it.recent.count to it.previous.count }
        assertEquals(1 to 0, counts(0))
        assertEquals(1 to 0, counts(27))
        assertEquals(0 to 1, counts(28))
        assertEquals(0 to 1, counts(55))
        assertEquals(0 to 0, counts(56))
        assertEquals(0 to 0, counts(-1)) // 未来
    }

    @Test
    fun `強さが6拍違えば比べない`() {
        val result = meter(recentSpeed = 11.0, recentHr = 156)
        assertEquals(RunningMeterStatus.DIFFERENT_EFFORT, result.status)
        assertNull(result.recent.paceSecondsPerKm)
    }

    @Test
    fun `強さが5拍の違いなら比べる`() {
        assertNotEquals(RunningMeterStatus.DIFFERENT_EFFORT, meter(recentHr = 155).status)
    }

    @Test
    fun `同じ心拍で速くなっていれば上がっている`() {
        val result = meter(previousSpeed = 9.0, recentSpeed = 9.6)
        assertEquals(RunningMeterStatus.UP, result.status)
        assertEquals(150, result.referenceHr)
        assertEquals(375.0, result.recent.paceSecondsPerKm!!, 1.0)
        assertEquals(400.0, result.previous.paceSecondsPerKm!!, 1.0)
    }

    @Test
    fun `同じ心拍で遅くなっていれば下がっている`() {
        assertEquals(RunningMeterStatus.DOWN, meter(previousSpeed = 9.6, recentSpeed = 9.0).status)
    }

    @Test
    fun `2パーセント未満の差は変化と言わない`() {
        val runs = (0 until 6).flatMap {
            listOf(hrRun(today.minusDays(it * 4L), 9.09), hrRun(today.minusDays(28 + it * 4L), 9.0))
        }
        val result = runningMeterOf(runs, today)
        assertEquals(RunningMeterStatus.UNCLEAR, result.status)
        assertNotNull(result.recent.paceSecondsPerKm)
    }

    @Test
    fun `中央値から16拍離れたランは使わない`() {
        val normal = window(today, 5, 9.0) + window(today.minusDays(28), 6, 9.0)
        val far = runningMeterOf(normal + hrRun(today.minusDays(1), 9.0, 166), today)
        assertEquals(11, far.recent.count + far.previous.count)
        val near = runningMeterOf(normal + hrRun(today.minusDays(1), 9.0, 165), today)
        assertEquals(12, near.recent.count + near.previous.count)
    }

    @Test
    fun `強く走っただけの人に変化ありと出すのはまれ`() {
        val wrong = (1..60).count { seed ->
            val random = java.util.Random(seed.toLong())
            val runs = (0 until 24).map {
                val daysAgo = random.nextInt(56)
                val hr = (150 + random.nextGaussian() * 8 + if (daysAgo < 28) 10 else 0).toInt()
                // 「速さ0の心拍」が、計算で仮に置いた80と違う(100の)人
                hrRun(today.minusDays(daysAgo.toLong()), 9.0 * (hr - 100) / 50 * exp(random.nextGaussian() * 0.035), hr)
            }
            runningMeterOf(runs, today).status in setOf(RunningMeterStatus.UP, RunningMeterStatus.DOWN)
        }
        assertTrue("60人中 $wrong 人で誤って変化ありと出た", wrong <= 6)
    }

    // ---- 今日の上限 ----

    private fun local(date: String, km: Double) = RunningEntity(date = date, dist = km)
    private fun local(daysAgo: Long, km: Double) = local(today.minusDays(daysAgo).toString(), km)

    @Test
    fun `直近30日の最長に1割足す`() {
        val limit = todayLimitOf(listOf(local(2, 4.0), local(5, 6.0), local(9, 5.0)), today)
        assertEquals(6.0, limit.longestKm!!, 1e-9)
        assertEquals(6.6, limit.limitKm!!, 1e-9)
    }

    @Test
    fun `上限は切り捨てる`() {
        val limit = todayLimitOf(listOf(local(2, 5.25), local(5, 3.0), local(9, 3.0)), today)
        assertEquals(5.7, limit.limitKm!!, 1e-9)
    }

    @Test
    fun `2回なら数字を出さない`() {
        val limit = todayLimitOf(listOf(local(2, 4.0), local(5, 6.0)), today)
        assertEquals(2, limit.runCount)
        assertNull(limit.longestKm)
        assertNull(limit.limitKm)
    }

    @Test
    fun `30日前は入れ31日前は入れない`() {
        val recent = listOf(local(1, 4.0), local(2, 4.0), local(3, 4.0))
        assertEquals(8.0, todayLimitOf(recent + local(30, 8.0), today).longestKm!!, 1e-9)
        assertEquals(4.0, todayLimitOf(recent + local(31, 8.0), today).longestKm!!, 1e-9)
    }

    @Test
    fun `今日のランは上限の計算に入れず超えたことだけ出す`() {
        val limit = todayLimitOf(listOf(local(0, 7.0), local(2, 6.0), local(5, 5.0), local(9, 5.0)), today)
        assertEquals(6.6, limit.limitKm!!, 1e-9)
        assertEquals(7.0, limit.todayKm!!, 1e-9)
        assertTrue(limit.exceeded)
    }

    @Test
    fun `今日2回走っても合計では見ない`() {
        val limit = todayLimitOf(
            listOf(local(0, 4.0), local(0, 4.0), local(2, 6.0), local(5, 5.0), local(9, 5.0)), today,
        )
        assertEquals(4.0, limit.todayKm!!, 1e-9)
        assertFalse(limit.exceeded)
    }

    @Test
    fun `未来の日付と読めない日付は無視する`() {
        val runs = listOf(local(1, 4.0), local(2, 4.0), local(3, 4.0), local(-1, 20.0), local("abc", 20.0))
        val limit = todayLimitOf(runs, today)
        assertEquals(3, limit.runCount)
        assertEquals(4.4, limit.limitKm!!, 1e-9)
    }

    @Test
    fun `同じランを2回数えない`() {
        val yesterday = today.minusDays(1)
        val merged = runHistoryOf(
            listOf(local(1, 6.0), local(3, 4.0), local(5, 4.0)),
            listOf(ghRun(yesterday, km = 6.0, minutes = 36.0)),
        )
        assertEquals(3, todayLimitOf(merged.records, today).runCount)
    }

    // ---- 脚トレのあとのラン ----

    private val start = LocalDate.of(2026, 1, 5)

    private fun training(date: LocalDate, part: BodyPart = BodyPart.LEG) = StrengthRecordWithSets(
        StrengthEntity(date = date.toString(), ex = "種目", part = part.id),
        emptyList(),
    )

    /** 2日おきのラン。前の日に脚トレをした回は [effect] だけ遅い */
    private fun runsAfterLegDays(
        count: Int,
        effect: Double,
        noise: Double,
        seed: Int = 1,
    ): Pair<List<HeartRateRun>, List<StrengthRecordWithSets>> {
        val random = Random(seed)
        val strength = mutableListOf(training(start.minusDays(5)))
        val runs = (0 until count).map { i ->
            val date = start.plusDays(i * 2L)
            val afterLegs = random.nextDouble() < 0.4
            if (afterLegs) strength += training(date.minusDays(1))
            val speed = 9.0 * (1 + (random.nextDouble() * 2 - 1) * noise)
            hrRun(date, if (afterLegs) speed * (1 - effect) else speed)
        }
        return runs to strength
    }

    @Test
    fun `脚トレの1日後と2日後だけを脚トレ後に数える`() {
        // 6日ごとに脚トレ、ランは毎日。最初と最後の2回ずつは、比べる前後の回が足りない
        val strength = (0 until 10).map { training(start.plusDays(it * 6L)) }
        val runs = (0 until 60).map { hrRun(start.plusDays(it.toLong()), 9.0) }
        val finding = legRunFindingOf(runs, strength)
        assertEquals(19, finding.after.count) // 1日後と2日後が10回ずつ、最初の1回を除く
        assertEquals(28, finding.others.count) // 3〜5日後が10回ずつ、最後の2回を除く。脚トレ当日は入れない
    }

    @Test
    fun `脚以外の筋トレは数えない`() {
        val runs = (0 until 30).map { hrRun(start.plusDays(it * 2L), 9.0) }
        val finding = legRunFindingOf(runs, listOf(training(start, BodyPart.CHEST)))
        assertEquals(0, finding.after.count)
        assertEquals(0, finding.others.count)
    }

    @Test
    fun `脚トレの記録が無ければ記録をためている途中`() {
        val runs = (0 until 30).map { hrRun(start.plusDays(it * 2L), 9.0) }
        val finding = legRunFindingOf(runs, emptyList())
        assertEquals(InsightVerdict.NOT_ENOUGH, finding.verdict)
        assertEquals(0, finding.others.count)
    }

    @Test
    fun `脚トレを始める前のランは使わない`() {
        val runs = (0 until 30).map { hrRun(start.plusDays(it * 2L), 9.0) }
        val finding = legRunFindingOf(runs, listOf(training(start.plusDays(39))))
        assertEquals(1, finding.after.count) // 40日目
        assertEquals(7, finding.others.count) // 42〜54日目
    }

    @Test
    fun `片方が7回なら平均を出さず8回なら比べる`() {
        // 4日ごとに脚トレ、その1日後と3日後に走る。前後の足りない両端を除くと、回数は両方とも cycles - 2
        fun finding(cycles: Int): LegRunFinding {
            val days = (0 until cycles).map { start.plusDays(it * 4L) }
            return legRunFindingOf(
                days.flatMap { listOf(hrRun(it.plusDays(1), 9.0), hrRun(it.plusDays(3), 9.0)) },
                days.map { training(it) },
            )
        }
        val seven = finding(9)
        assertEquals(7, seven.after.count)
        assertEquals(InsightVerdict.NOT_ENOUGH, seven.verdict)
        assertNull(seven.after.meanPct)
        assertTrue(seven.note!!.contains("あと1回"))
        val eight = finding(10)
        assertEquals(8, eight.after.count)
        assertEquals(InsightVerdict.NO_DIFFERENCE, eight.verdict)
        assertNotNull(eight.after.meanPct)
    }

    @Test
    fun `脚トレのあと5パーセント遅い人には傾向を出す`() {
        val (runs, strength) = runsAfterLegDays(60, effect = 0.05, noise = 0.015)
        val finding = legRunFindingOf(runs, strength)
        assertEquals(InsightVerdict.LIKELY, finding.verdict)
        val diff = finding.after.meanPct!! - finding.others.meanPct!!
        assertTrue("差は$diff", diff in -7.0..-3.0)
    }

    @Test
    fun `影響の無い人に傾向と言うのはまれ`() {
        val wrong = (1..60).count { seed ->
            val (runs, strength) = runsAfterLegDays(60, effect = 0.0, noise = 0.06, seed = seed)
            legRunFindingOf(runs, strength).verdict == InsightVerdict.LIKELY
        }
        assertTrue("60人中 $wrong 人で誤って傾向と出た", wrong <= 6)
    }

    @Test
    fun `全体で伸びているだけなら調子は0付近`() {
        val runs = (0 until 40).map { hrRun(start.plusDays(it * 3L), 8.0 + it * 0.05) }
        // 1回おきに、ランの前の日に脚トレをする
        val strength = runs.filterIndexed { i, _ -> i % 2 == 0 }.map { training(it.date.minusDays(1)) }
        val finding = legRunFindingOf(runs, strength)
        assertEquals(0.0, finding.after.meanPct!!, 0.2)
        assertEquals(0.0, finding.others.meanPct!!, 0.2)
    }

    @Test
    fun `記録が空でも落ちない`() {
        val insights = runningInsightsOf(RunHistory(), emptyList(), today)
        assertEquals(RunningMeterStatus.NO_HEART_RATE, insights.meter.status)
        assertNull(insights.limit.limitKm)
        assertEquals(InsightVerdict.NOT_ENOUGH, insights.leg.verdict)
    }

    // ---- 画面で誤解させないこと ----

    @Test
    fun `上限を超えたかは切り捨てる前の値で決める`() {
        fun limit(longest: Double, todayKm: Double) =
            todayLimitOf(listOf(local(0, todayKm), local(2, longest), local(5, 3.0), local(9, 3.0)), today)
        assertTrue(limit(6.0, 6.62).exceeded)
        assertFalse(limit(6.0, 6.6).exceeded)
        assertFalse(limit(5.25, 5.74).exceeded) // 5.25 × 1.1 = 5.775
    }

    @Test
    fun `上限と比べる距離は小数第2位まで出す`() {
        assertEquals("6.62", formatKm(6.62))
        assertEquals("5.98", formatKm(5.98))
        assertEquals("6.6", formatKm(6.6))
        assertEquals("6", formatKm(6.0))
        assertEquals("10", formatKm(10.0))
    }

    @Test
    fun `脚トレ後が遅いか速いかを言葉で出す`() {
        val (slowRuns, slowStrength) = runsAfterLegDays(60, effect = 0.05, noise = 0.015)
        val slow = legRunFindingOf(slowRuns, slowStrength).summary!!
        assertTrue(slow, slow.startsWith("脚トレの1〜2日後は、それ以外より約") && slow.endsWith("%遅い"))
        val (fastRuns, fastStrength) = runsAfterLegDays(60, effect = -0.05, noise = 0.015)
        val fast = legRunFindingOf(fastRuns, fastStrength).summary!!
        assertTrue(fast, fast.endsWith("%速い"))
        assertNull(legRunFindingOf(emptyList(), emptyList()).summary)
    }

    // ---- 心拍の換算が、実際の比較に使われていること ----

    @Test
    fun `4拍強く走って速かっただけなら上がったと言わない`() {
        // 速さが (心拍 - 80) に比例する＝走力は同じ
        val result = meter(previousSpeed = 9.0 * 68 / 70, previousHr = 148, recentSpeed = 9.0 * 72 / 70, recentHr = 152)
        assertEquals(RunningMeterStatus.UNCLEAR, result.status)
        assertEquals(result.previous.paceSecondsPerKm!!, result.recent.paceSecondsPerKm!!, 1e-6)
    }

    @Test
    fun `脚トレ後に弱く走って遅かっただけなら差は見えない`() {
        val days = (0 until 12).map { start.plusDays(it * 4L) }
        val runs = days.flatMap {
            listOf(hrRun(it.plusDays(1), 9.0 * 65 / 70, 145), hrRun(it.plusDays(3), 9.0 * 75 / 70, 155))
        }
        val finding = legRunFindingOf(runs, days.map { training(it) })
        assertEquals(InsightVerdict.NO_DIFFERENCE, finding.verdict)
        assertEquals(0.0, finding.after.meanPct!!, 1e-6)
    }

    @Test
    fun `日付や終わりの時刻が読めなくても落ちずに残りを使う`() {
        val insights = runningInsightsOf(
            history(
                ghRun(today.minusDays(1)),
                ghRun(today.minusDays(2)).copy(id = "bad-end", endAt = "?"),
                ghRun(today.minusDays(3)).copy(id = "bad-date", date = "?"),
            ),
            emptyList(),
            today,
        )
        assertEquals(1, insights.meter.recent.count)
        assertEquals(2, insights.limit.runCount)
    }
}
