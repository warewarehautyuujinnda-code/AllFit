package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthSetEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RecordEditTest {
    private fun set(id: String, index: Int) =
        StrengthSetEntity(id = id, recordId = "r", setIndex = index, weight = 60.0, reps = 10, rpe = 8.0)

    private val current = listOf(set("b", 1), set("a", 0), set("c", 2))

    @Test
    fun `値を直しても、セットの id は元のまま`() {
        val edited = listOf(SetValues(62.5, 8, null), SetValues(60.0, 10, 8.0), SetValues(60.0, 10, 8.0))
        val changes = setChangesOf("r", current, edited)
        assertEquals(listOf("a", "b", "c"), changes.upserts.map { it.id })
        assertEquals(listOf(62.5, 8, null), changes.upserts[0].run { listOf(weight, reps, rpe) })
        assertTrue(changes.removedIds.isEmpty())
    }

    @Test
    fun `セットを減らしたら、余った分だけを消す`() {
        val changes = setChangesOf("r", current, listOf(SetValues(60.0, 10, null)))
        assertEquals(listOf("a"), changes.upserts.map { it.id })
        assertEquals(listOf("b", "c"), changes.removedIds)
    }

    @Test
    fun `セットを増やしたら、続きの番号で足す`() {
        val changes = setChangesOf("r", current, List(4) { SetValues(null, 5, null) })
        assertEquals(listOf(0, 1, 2, 3), changes.upserts.map { it.setIndex })
        assertEquals("r", changes.upserts.last().recordId)
        assertEquals(4, changes.upserts.map { it.id }.toSet().size)
    }

    @Test
    fun `入力欄に戻しても数値が丸まらない`() {
        listOf("52.25" to 52.25, "60" to 60.0, "100" to 100.0, "7.5" to 7.5)
            .forEach { (text, value) -> assertEquals(text, inputTextOf(value)) }
    }
}
