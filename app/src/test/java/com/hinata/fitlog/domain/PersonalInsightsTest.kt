package com.hinata.fitlog.domain

import com.hinata.fitlog.data.GoogleHealthMeal
import com.hinata.fitlog.data.entity.MealEntity
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.data.entity.StrengthEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import com.hinata.fitlog.data.entity.StrengthSetEntity
import java.time.LocalDate
import java.time.ZoneId
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** じぶん研究所(FR-17)。本人の記録から、本人の傾向だけを取り出せているか */
class PersonalInsightsTest {
    private val zone = ZoneId.of("Asia/Tokyo")
    private val start = LocalDate.of(2026, 1, 5)

    private fun record(
        date: LocalDate,
        weight: Double,
        ex: String = "スクワット",
        part: BodyPart = BodyPart.LEG,
        reps: Int = 8,
        rpe: Double? = null,
        createdAt: String? = null,
    ): StrengthRecordWithSets {
        val id = "$date-$ex"
        return StrengthRecordWithSets(
            StrengthEntity(id = id, date = date.toString(), ex = ex, part = part.id, createdAt = createdAt),
            listOf(StrengthSetEntity(recordId = id, setIndex = 0, weight = weight, reps = reps, rpe = rpe)),
        )
    }

    private fun run(date: LocalDate) = RunningEntity(id = "run-$date", date = date.toString(), dist = 5.0)

    private fun List<InsightFinding>.of(factor: InsightFactor) = first { it.factor == factor }

    /** 3日おきの脚の日。[effect] は前日に走った日の落ち込み(割合)。走るかどうかはでたらめに決める */
    private fun legDays(count: Int, effect: Double, seed: Int = 1): Pair<List<StrengthRecordWithSets>, List<RunningEntity>> {
        val random = Random(seed)
        val runs = mutableListOf(run(start.minusDays(5)))
        val records = (0 until count).map { i ->
            val date = start.plusDays(i * 3L)
            val ran = random.nextBoolean()
            if (ran) runs += run(date.minusDays(1))
            val noise = 1 + (random.nextDouble() - 0.5) * 0.03
            record(date, (80 + i * 0.5) * noise * (if (ran) 1 - effect else 1.0))
        }
        return records to runs
    }

    @Test
    fun `一定のペースで伸びているだけなら調子は0付近になる`() {
        val records = (0 until 20).map { record(start.plusDays(it * 3L), 60.0 + it) }
        val performances = performancesOf(records, zone)
        assertEquals(16, performances.size) // 前後2回ずつは、比べる相手が足りない
        assertTrue(performances.all { kotlin.math.abs(it.deviationPct) < 1e-9 })
    }

    @Test
    fun `長いブランクをはさんだ回とは比べない`() {
        val before = (0 until 3).map { record(start.plusDays(it * 3L), 100.0) }
        val after = (0 until 3).map { record(start.plusDays(200 + it * 3L), 60.0) }
        assertTrue(performancesOf(before + after, zone).isEmpty())
    }

    @Test
    fun `RPEがそろっていれば控えめにした日を弱い日と数えない`() {
        // 100kg×8 をきつく(RPE10)と、同じ力で余力を4回残した日(8回×RPE6 相当の重量)を交互に置く
        val hard = 100.0
        val easy = 100.0 * (1 + 8 / 30.0) / (1 + 12 / 30.0)
        val records = (0 until 20).map { i ->
            record(start.plusDays(i * 3L), if (i % 2 == 0) hard else easy, rpe = if (i % 2 == 0) 10.0 else 6.0)
        }
        assertTrue(performancesOf(records, zone).all { kotlin.math.abs(it.deviationPct) < 1e-9 })
        // RPE が無ければ差が出てしまう
        val noRpe = records.map { r -> r.copy(sets = r.sets.map { it.copy(rpe = null) }) }
        assertTrue(performancesOf(noRpe, zone).any { kotlin.math.abs(it.deviationPct) > 3 })
    }

    @Test
    fun `前日のランで脚が落ちる人にはその傾向を出す`() {
        val (records, runs) = legDays(60, effect = 0.05)
        val finding = personalInsightsOf(records, runs, emptyMap(), zone).of(InsightFactor.RUN_LEG)
        assertEquals(InsightVerdict.LIKELY, finding.verdict)
        assertTrue("差は${finding.diffPct}", finding.diffPct!! in -7.0..-3.0)
    }

    @Test
    fun `影響の無い人に傾向と言ってしまうことはまれ`() {
        val wrong = (1..60).count { seed ->
            val (records, runs) = legDays(60, effect = 0.0, seed = seed)
            personalInsightsOf(records, runs, emptyMap(), zone).any { it.verdict == InsightVerdict.LIKELY }
        }
        assertTrue("60人中 $wrong 人で誤って傾向と出た", wrong <= 6)
    }

    @Test
    fun `回数が足りないうちは結論を出さずあと何回かを出す`() {
        val (records, runs) = legDays(10, effect = 0.2)
        val finding = personalInsightsOf(records, runs, emptyMap(), zone).of(InsightFactor.RUN_LEG)
        assertEquals(InsightVerdict.NOT_ENOUGH, finding.verdict)
        assertTrue(finding.note!!.contains("あと"))
    }

    @Test
    fun `ランを記録し始める前の日は走っていない日に数えない`() {
        val records = (0 until 30).map { record(start.plusDays(it * 3L), 80.0) }
        val finding = personalInsightsOf(records, listOf(run(start.plusDays(200))), emptyMap(), zone)
            .of(InsightFactor.RUN_LEG)
        assertEquals(0, finding.a.count + finding.b.count)
    }

    @Test
    fun `いつも同じ間隔なら比べられないと出す`() {
        val records = (0 until 40).map { record(start.plusDays(it * 3L), 80.0) }
        val finding = personalInsightsOf(records, emptyList(), emptyMap(), zone).of(InsightFactor.REST)
        assertEquals(InsightVerdict.NOT_ENOUGH, finding.verdict)
        assertEquals("休む日数がいつもほぼ同じなので、まだ比べられません", finding.note)
    }

    @Test
    fun `食事は手入力とGoogle Healthを足し記録漏れの日は使わない`() {
        val day = LocalDate.of(2026, 12, 1)
        fun gh(date: LocalDate, kcal: Double, carbs: Double) =
            GoogleHealthMeal(id = "g$date", eatenAt = "${date}T12:00:00+09:00", date = "$date", kcal = kcal, carbG = carbs)
        val result = loggedCarbsByDate(
            listOf(MealEntity(date = "$day", name = "朝", kcal = 600, c = 100.0)),
            listOf(gh(day, 700.0, 150.0), gh(day.plusDays(1), 500.0, 80.0)),
        )
        assertEquals(mapOf(day to 250.0), result)
    }

    @Test
    fun `後日まとめて入力した記録の時刻は使わない`() {
        val records = (0 until 6).map {
            val date = start.plusDays(it * 3L)
            // 1件だけ翌日に入力。UTC の 11:00 は日本の 20:00
            val logged = if (it == 2) date.plusDays(1) else date
            record(date, 80.0, createdAt = "${logged}T11:00:00Z")
        }
        val performances = performancesOf(records, zone)
        assertNull(performances.first { it.date == start.plusDays(6) }.loggedAt)
        assertTrue(performances.first { it.date == start.plusDays(9) }.loggedAt != null)
    }

    @Test
    fun `最初にやった種目のほうが強い人にはその傾向を出す`() {
        val random = Random(3)
        val records = (0 until 40).flatMap { i ->
            val date = start.plusDays(i * 3L)
            val benchFirst = random.nextBoolean()
            fun of(ex: String, first: Boolean) = record(
                date, 60.0 * (if (first) 1.0 else 0.94) * (1 + (random.nextDouble() - 0.5) * 0.02),
                ex = ex, part = BodyPart.CHEST, createdAt = "${date}T${if (first) "10" else "11"}:00:00Z",
            )
            listOf(of("ベンチプレス", benchFirst), of("ダンベルフライ", !benchFirst))
        }
        val finding = personalInsightsOf(records, emptyList(), emptyMap(), zone).of(InsightFactor.ORDER)
        assertEquals(InsightVerdict.LIKELY, finding.verdict)
        assertTrue(finding.diffPct!! > 3)
    }

    @Test
    fun `Holm法は小さいp値ほど厳しくし順序を崩さない`() {
        val adjusted = holmAdjust(mapOf("a" to 0.01, "b" to 0.04, "c" to 0.03))
        assertEquals(0.03, adjusted.getValue("a"), 1e-9)
        assertEquals(0.06, adjusted.getValue("c"), 1e-9)
        assertEquals(0.06, adjusted.getValue("b"), 1e-9)
    }

    @Test
    fun `今日の一言は昨日走った日にだけ出る`() {
        val (records, runs) = legDays(60, effect = 0.05)
        val findings = personalInsightsOf(records, runs, emptyMap(), zone)
            .filter { it.factor == InsightFactor.RUN_LEG }
        val today = LocalDate.of(2026, 12, 23)
        assertTrue(todayInsightNotes(findings, records, runs, emptyMap(), today).isEmpty())
        val notes = todayInsightNotes(findings, records, runs + run(today.minusDays(1)), emptyMap(), today)
        assertEquals(1, notes.size)
        assertTrue(notes[0], notes[0].contains("脚の種目") && notes[0].contains("低め"))
    }

    @Test
    fun `炭水化物の一言は昨日の量に合わせて向きが変わる`() {
        val finding = InsightFinding(
            InsightFactor.CARBS, InsightVerdict.HINT,
            InsightGroup("多い", 10, 1.5), InsightGroup("少ない", 10, -1.0), threshold = 250.0,
        )
        val today = LocalDate.of(2026, 12, 23)
        fun note(carbs: Double) =
            todayInsightNotes(listOf(finding), emptyList(), emptyList(), mapOf(today.minusDays(1) to carbs), today).single()
        assertTrue(note(300.0).contains("高め"))
        assertTrue(note(200.0).contains("低め"))
    }

    @Test
    fun `次の実験は結論に近いものを選ぶ`() {
        fun finding(factor: InsightFactor, a: Int, b: Int) = InsightFinding(
            factor, InsightVerdict.NOT_ENOUGH, InsightGroup("a", a, null), InsightGroup("b", b, null),
        )
        val near = finding(InsightFactor.TIME, 7, 8)
        assertEquals(near, nextExperimentOf(listOf(finding(InsightFactor.CARBS, 0, 0), finding(InsightFactor.REST, 2, 8), near)))
        assertNull(nextExperimentOf(listOf(finding(InsightFactor.CARBS, 0, 0))))
    }
}
