package com.hinata.fitlog.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class RecordDateTest {
    private val night = "2026-12-23"
    private val morning = "2026-12-24"

    @Test
    fun `日付を選んでいなければ、日をまたぐと今日に変わる`() {
        val date = RecordDate()
        assertEquals(night, date.on(night))
        assertEquals(morning, date.on(morning))
    }

    @Test
    fun `自分で選んだ過去の日は、日をまたいでも変えない`() {
        val date = RecordDate.pick("2026-12-20", today = night)
        assertEquals("2026-12-20", date.on(night))
        assertEquals("2026-12-20", date.on(morning))
    }

    @Test
    fun `今日を選び直したら、また今日に追従する`() {
        assertEquals(morning, RecordDate.pick(night, today = night).on(morning))
    }
}
