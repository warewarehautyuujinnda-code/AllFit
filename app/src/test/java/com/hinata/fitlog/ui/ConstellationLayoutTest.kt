package com.hinata.fitlog.ui

import com.hinata.fitlog.ui.navigation.computeDockNodePositions
import com.hinata.fitlog.ui.theme.constellationFormationFor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 今後のタブ増減や機能追加でも、三角ナビゲーションと星座幾何学ラインの座標計算が
 * 画面外へはみ出したり重なったりしないことを検証する単体テスト。
 */
class ConstellationLayoutTest {

    @Test
    fun dockNodesStayInBoundsAndOrderedForAllTabCounts() {
        for (count in 1..8) {
            val positions = computeDockNodePositions(count)
            assertEquals("count=$count", count, positions.size)

            positions.forEach { pos ->
                assertTrue("x out of bounds for count=$count: ${pos.xFraction}", pos.xFraction in 0.05f..0.95f)
                assertTrue("y out of bounds for count=$count: ${pos.yFraction}", pos.yFraction in 0.30f..0.75f)
            }

            for (i in 0 until positions.lastIndex) {
                val gap = positions[i + 1].xFraction - positions[i].xFraction
                assertTrue("nodes overlap or unsorted for count=$count at $i: gap=$gap", gap > 0.08f)
            }
        }
    }

    @Test
    fun dockNodesEmptyWhenCountIsZero() {
        assertTrue(computeDockNodePositions(0).isEmpty())
    }

    @Test
    fun constellationFormationsAreDeterministicAndDistinctAcrossSeeds() {
        val formations = (1..8).map { seed ->
            val first = constellationFormationFor(seed)
            val second = constellationFormationFor(seed)
            assertEquals("deterministic for seed=$seed", first, second)
            assertEquals("vertex count for seed=$seed", 13, first.size)
            first.forEach { pt ->
                assertTrue("x in bounds: ${pt.x}", pt.x in 0.02f..0.98f)
                assertTrue("y in bounds: ${pt.y}", pt.y in 0.04f..0.86f)
            }
            first
        }

        // 隣り合う画面で必ず異なる星座フォーメーションになること
        for (i in 0 until formations.lastIndex) {
            assertNotEquals("adjacent formations should morph", formations[i], formations[i + 1])
        }
    }
}
