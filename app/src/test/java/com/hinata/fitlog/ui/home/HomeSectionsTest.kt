package com.hinata.fitlog.ui.home

import com.hinata.fitlog.ui.navigation.Destination
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeSectionsTest {

    @Test
    fun `すべてのタブを出しているときは どのカードも出す`() {
        val all = Destination.entries.filter { it.toggleable }.toSet()
        assertEquals(HomeSections(showMeal = true, showRunning = true), HomeSections.of(all))
    }

    @Test
    fun `ラン・食事のタブを隠したら 摂取カロリーとラン目標を出さない`() {
        val visible = setOf(Destination.WEIGHT, Destination.STRENGTH, Destination.DATA)
        assertEquals(HomeSections(showMeal = false, showRunning = false), HomeSections.of(visible))
    }

    @Test
    fun `片方だけ隠したら そちらのカードだけ出さない`() {
        val visible = setOf(Destination.WEIGHT, Destination.STRENGTH, Destination.MEAL)
        assertEquals(HomeSections(showMeal = true, showRunning = false), HomeSections.of(visible))
    }
}
