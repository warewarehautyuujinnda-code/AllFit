package com.hinata.fitlog.data

import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class BackupWeightGoalTest {
    private val json = Json { encodeDefaults = true }

    @Test
    fun `目標体重は書き出して読み戻せる`() {
        val text = json.encodeToString(FitLogBackup.serializer(), FitLogBackup(weightGoalKg = 65.3))
        assertEquals(65.3, json.decodeFromString(FitLogBackup.serializer(), text).weightGoalKg!!, 1e-9)
    }

    @Test
    fun `目標が無ければ項目を書かない（ラズパイへ送る形を変えない）`() {
        val text = json.encodeToString(FitLogBackup.serializer(), FitLogBackup())
        assertFalse(text, text.contains("weightGoalKg"))
        assertNull(json.decodeFromString(FitLogBackup.serializer(), text).weightGoalKg)
    }
}
