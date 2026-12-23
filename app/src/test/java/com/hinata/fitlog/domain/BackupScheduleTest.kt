package com.hinata.fitlog.domain

import java.time.Instant
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BackupScheduleTest {
    private val now = Instant.parse("2026-12-23T12:00:00Z")
    private val tokyo = ZoneId.of("Asia/Tokyo")

    @Test
    fun `一度もとっていなければ、すぐにとる`() = assertTrue(isBackupDue(null, now))

    @Test
    fun `7日たつまではとらず、7日ちょうどからとる`() {
        assertFalse(isBackupDue(Instant.parse("2026-12-16T12:00:01Z"), now))
        assertTrue(isBackupDue(Instant.parse("2026-12-16T12:00:00Z"), now))
    }

    @Test
    fun `前回が未来の日時でも、止まったままにならない`() =
        assertTrue(isBackupDue(Instant.parse("2027-01-01T00:00:00Z"), now))

    @Test
    fun `経過は端末の暦日で数える`() {
        assertEquals("まだありません", lastBackupLabel(null, now, tokyo))
        // 日本時間で 12/23 0:30 と 12/22 23:30
        assertEquals("今日", lastBackupLabel(Instant.parse("2026-12-22T15:30:00Z"), now, tokyo))
        assertEquals("1日前", lastBackupLabel(Instant.parse("2026-12-22T14:30:00Z"), now, tokyo))
    }
}
