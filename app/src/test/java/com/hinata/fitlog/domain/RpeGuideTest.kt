package com.hinata.fitlog.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** RPE の数字を「あと何回できたか」の言葉にする */
class RpeGuideTest {

    @Test
    fun `整数の RPE は、あと何回できたかになる`() {
        assertEquals("もう1回もできない", rpeMeaning("10"))
        assertEquals("あと1回できた", rpeMeaning("9"))
        assertEquals("あと2回できた", rpeMeaning("8"))
        assertEquals("あと3回できた", rpeMeaning(" 7 "))
        assertEquals("あと4回できた", rpeMeaning("6"))
    }

    @Test
    fun `間の RPE は、回数を幅で出す`() {
        assertEquals("あと0〜1回できた", rpeMeaning("9.5"))
        assertEquals("あと1〜2回できた", rpeMeaning("8.5"))
    }

    @Test
    fun `6 より小さい RPE は、回数を言い切らない`() {
        assertEquals("まだかなり余裕があった", rpeMeaning("5.5"))
        assertEquals("まだかなり余裕があった", rpeMeaning("1"))
    }

    @Test
    fun `空欄や、保存できない値には何も出さない`() {
        listOf("", " ", "abc", "0", "11", "NaN").forEach { assertNull(it, rpeMeaning(it)) }
    }

    @Test
    fun `早見表の言葉は、入力したときに出る言葉と食い違わない`() {
        assertEquals(listOf("10", "9", "8", "7", "6"), RPE_GUIDE.map { it.rpe })
        RPE_GUIDE.drop(1).forEach { assertEquals("${it.short}できた", rpeMeaning(it.rpe)) }
    }
}
