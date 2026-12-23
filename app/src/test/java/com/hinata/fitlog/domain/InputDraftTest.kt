package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class InputDraftTest {
    private val hour = 60 * 60 * 1000L
    private fun last(index: Int, weight: Double?, reps: Int?) =
        StrengthSetEntity(recordId = "r", setIndex = index, weight = weight, reps = reps, rpe = 9.0)

    @Test
    fun `途中の内容は6時間まで使い、それより古いものは使わない`() {
        assertTrue(isDraftFresh(savedAtMs = 0, nowMs = 6 * hour))
        assertFalse(isDraftFresh(savedAtMs = 0, nowMs = 6 * hour + 1))
        assertFalse("端末の時計が戻ったとき", isDraftFresh(savedAtMs = hour, nowMs = 0))
    }

    @Test
    fun `前回の重量と回数をセットの順に入れ、RPE は入れない`() {
        val filled = fillFromLast(listOf(DraftSet()), listOf(last(1, 50.0, 8), last(0, 52.25, 10)))
        assertEquals(listOf(DraftSet("52.25", "10"), DraftSet("50", "8")), filled)
    }

    @Test
    fun `完了にしたセットは、前回の内容で上書きしない`() {
        val done = DraftSet("55", "9", "8", done = true)
        val filled = fillFromLast(listOf(done, DraftSet("1", "1")), listOf(last(0, 50.0, 8), last(1, 50.0, 7)))
        assertEquals(listOf(done, DraftSet("50", "7")), filled)
        assertEquals(listOf(DraftSet("50", "8"), done), fillFromLast(listOf(DraftSet(), done), listOf(last(0, 50.0, 8))))
    }

    @Test
    fun `休憩の残りは、終わるまで0にならない`() {
        assertEquals(90, restRemainingSec(90_000, 0))
        assertEquals(1, restRemainingSec(90_000, 89_999))
        assertEquals(0, restRemainingSec(90_000, 90_000))
        assertEquals(0, restRemainingSec(90_000, 95_000))
        assertEquals("1:05", formatRest(65))
    }
}
