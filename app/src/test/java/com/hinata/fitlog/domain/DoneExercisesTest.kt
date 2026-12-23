package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

class DoneExercisesTest {
    private fun record(date: String, ex: String) =
        StrengthRecordWithSets(StrengthEntity(date = date, ex = ex), emptyList())

    @Test
    fun `その日に記録した種目だけを、名前の前後の空白を除いて返す`() {
        val records = listOf(
            record("2026-12-23", " ベンチプレス "),
            record("2026-12-23", "ベンチプレス"),
            record("2026-12-22", "スクワット"),
        )
        assertEquals(setOf("ベンチプレス"), exercisesDoneOn(records, LocalDate.of(2026, 12, 23)))
    }
}
