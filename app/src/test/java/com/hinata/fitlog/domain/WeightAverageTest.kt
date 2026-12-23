package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.WeightEntity
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WeightAverageTest {
    private val start = LocalDate.of(2026, 12, 1)
    private fun w(day: Long, kg: Double) = WeightEntity(date = start.plusDays(day).toString(), weight = kg)

    @Test
    fun `平均はその日を含む7日間で、8日前の記録は入れない`() {
        val averages = weightAveragesByDate(listOf(w(0, 80.0), w(6, 70.0), w(7, 72.0)))
        assertEquals(75.0, averages.getValue("2026-12-07"), 1e-9)
        assertEquals(71.0, averages.getValue("2026-12-08"), 1e-9)
    }

    @Test
    fun `同じ日に何度量っても1日分として数える`() {
        val averages = weightAveragesByDate(listOf(w(0, 70.0), w(1, 72.0), w(1, 74.0), w(1, 76.0)))
        assertEquals(72.0, averages.getValue("2026-12-02"), 1e-9)
    }

    @Test
    fun `週あたりの増減は、並び順によらず傾きから出す`() {
        val steady = (0L..20L).map { w(it, 70.0 - it * 0.1) }
        assertEquals(-0.7, weeklyWeightPace(steady.shuffled())!!, 1e-9)
    }

    @Test
    fun `1日だけの上下では、端の2点の差ほど動かない`() {
        val spike = (0L..20L).map { w(it, if (it == 20L) 72.0 else 70.0) }
        assertEquals(true, weeklyWeightPace(spike)!! < 0.4)
    }

    @Test
    fun `4週間より前の記録はペースに入れない`() {
        val old = (0L..9L).map { w(it, 90.0) }
        val recent = (60L..80L).map { w(it, 70.0) }
        assertEquals(0.0, weeklyWeightPace(old + recent)!!, 1e-9)
    }

    @Test
    fun `記録した日が少ない・期間が短いときはペースを出さない`() {
        assertNull(weeklyWeightPace(emptyList()))
        assertNull(weeklyWeightPace(listOf(w(0, 70.0), w(10, 70.0), w(20, 69.0))))
        assertNull(weeklyWeightPace((0L..13L).map { w(it, 70.0) }))
    }

    @Test
    fun `表示期間を変えても、同じ日の平均は変わらない`() {
        val all = (0L..60L).map { w(it, 70.0 + it % 5) }.reversed()
        val today = start.plusDays(60)
        val short = weightTrendOf(all, TrendPeriod.ONE_MONTH, today)
        val long = weightTrendOf(all, TrendPeriod.ALL, today)
        assertEquals(short.points.size, short.averages.size)
        assertEquals(long.averages.takeLast(short.averages.size), short.averages)
    }
}
