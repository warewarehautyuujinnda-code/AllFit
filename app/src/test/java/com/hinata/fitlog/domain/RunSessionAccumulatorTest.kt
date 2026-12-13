package com.hinata.fitlog.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RunSessionAccumulatorTest {

    @Test
    fun `精度が20mを超える位置情報は距離にも経路にも含めない`() {
        val acc = RunSessionAccumulator(runId = "run-1", startDate = "2026-12-13")

        assertFalse(acc.recordLocation(35.6812, 139.7671, accuracyMeters = 20.1f))
        assertFalse(acc.recordLocation(35.6822, 139.7671, accuracyMeters = Float.NaN))
        assertTrue(acc.recordLocation(35.6812, 139.7671, accuracyMeters = 20.0f))
        assertTrue(acc.recordLocation(35.6822, 139.7671, accuracyMeters = 5.0f))

        val result = acc.finish(elapsedSec = 60, createdAt = "2026-12-13T00:00:00Z")
        assertNotNull(result)
        assertEquals(2, result!!.points.size)
        assertEquals(0, result.points[0].sequence)
        assertEquals(1, result.points[1].sequence)
        assertTrue(result.run.dist > 0.1)
    }

    @Test
    fun `1分を超えるたびにスプリットが追加される`() {
        val acc = RunSessionAccumulator(runId = "run-1", startDate = "2026-12-13")
        acc.recordLocation(35.6812, 139.7671, accuracyMeters = 5f)

        val before1Min = acc.advanceElapsed(59)
        assertTrue(before1Min.splits.isEmpty())

        acc.recordLocation(35.6822, 139.7671, accuracyMeters = 5f)
        val at1Min = acc.advanceElapsed(60)
        assertEquals(1, at1Min.splits.size)
        assertEquals(1, at1Min.splits[0].minuteIndex)
        assertEquals(at1Min.distanceKm, at1Min.splits[0].distanceKm, 1e-6)

        // 同じ分の中では重複追加しない
        val still1Min = acc.advanceElapsed(119)
        assertEquals(1, still1Min.splits.size)

        // 2分到達で2件目を追加
        val at2Min = acc.advanceElapsed(120)
        assertEquals(2, at2Min.splits.size)
        assertEquals(2, at2Min.splits[1].minuteIndex)
    }

    @Test
    fun `10秒未満または距離0kmの計測は保存しない`() {
        val shortAcc = RunSessionAccumulator(runId = "run-short", startDate = "2026-12-13")
        shortAcc.recordLocation(35.6812, 139.7671, accuracyMeters = 5f)
        shortAcc.recordLocation(35.6822, 139.7671, accuracyMeters = 5f)
        assertNull(shortAcc.finish(elapsedSec = 9, createdAt = "2026-12-13T00:00:00Z"))

        val stationaryAcc = RunSessionAccumulator(runId = "run-zero", startDate = "2026-12-13")
        stationaryAcc.recordLocation(35.6812, 139.7671, accuracyMeters = 5f)
        assertNull(stationaryAcc.finish(elapsedSec = 60, createdAt = "2026-12-13T00:00:00Z"))
    }

    @Test
    fun `10秒以上かつ移動ありなら記録と内訳を返す`() {
        val acc = RunSessionAccumulator(runId = "run-ok", startDate = "2026-12-13")
        acc.recordLocation(35.6812, 139.7671, accuracyMeters = 5f)
        acc.recordLocation(35.6822, 139.7671, accuracyMeters = 5f)
        acc.advanceElapsed(60)

        val result = acc.finish(elapsedSec = 90, createdAt = "2026-12-13T01:23:45Z")
        assertNotNull(result)
        assertEquals("run-ok", result!!.run.id)
        assertEquals("2026-12-13", result.run.date)
        assertEquals(1.5, result.run.min!!, 1e-6)
        assertEquals("2026-12-13T01:23:45Z", result.run.createdAt)
        assertEquals(1, result.splits.size)
        assertEquals(2, result.points.size)
    }
}
