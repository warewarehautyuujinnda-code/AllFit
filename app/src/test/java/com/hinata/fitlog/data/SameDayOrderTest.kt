package com.hinata.fitlog.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 同じ日に2回記録したとき、後から入れた方が先に並ぶこと（Issue #137）。
 * id はランダムなので、登録日時より先に id で並べると「最新体重」や「前回」が偶然で決まってしまう。
 */
class SameDayOrderTest {
    @Test
    fun `体重と筋トレの一覧は、同じ日の中を登録日時の新しい順に並べる`() {
        listOf("WeightDao.kt" to "weight", "StrengthDao.kt" to "strength").forEach { (name, table) ->
            val path = "src/main/java/com/hinata/fitlog/data/dao/$name"
            val file = listOf(File(path), File("app/$path")).firstOrNull { it.isFile }
            assertTrue("$name が見つからない（検査できていない）", file != null)
            val orders = Regex("SELECT \\* FROM $table ORDER BY ([^\"]+)").findAll(file!!.readText())
                .map { it.groupValues[1] }.toList()
            assertEquals(List(2) { "date DESC, createdAt DESC, id DESC" }, orders)
        }
    }
}
