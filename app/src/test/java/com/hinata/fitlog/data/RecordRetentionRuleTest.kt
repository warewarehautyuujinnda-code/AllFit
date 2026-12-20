package com.hinata.fitlog.data

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「記録をまとめて消す機能を置かない」という決まり（AGENTS.md・Issue #116）をコード側で守り続けるための検査。
 *
 * 毎日の実データ（体重・食事・トレーニング）を誤操作ひとつで全部失わないよう、
 * 「すべての記録を削除」（旧 FR-13）は画面からもコードからも外した。
 * あとから同じ入り口が戻ってこないよう、ソースを走査して確かめる。
 *
 * コメントは検査の対象外（この決まり自体をコメントで説明できるようにするため）。
 */
class RecordRetentionRuleTest {

    private val mainSources: List<File> by lazy {
        val roots = listOf(File("src/main/java"), File("app/src/main/java"))
        val root = roots.firstOrNull { it.isDirectory }
        assertTrue(
            "main のソースが見つからない（検査できていない）: " + roots.joinToString { it.absolutePath },
            root != null,
        )
        root!!.walkTopDown().filter { it.isFile && it.extension == "kt" }.toList()
    }

    private fun codeOf(file: File): String = file.readText()
        .replace(Regex("/\\*.*?\\*/", RegexOption.DOT_MATCHES_ALL), "")
        .lines()
        .joinToString("\n") { it.substringBefore("//") }

    @Test
    fun `DAOに条件なしでテーブルを空にするクエリが無い`() {
        val daos = mainSources.filter { it.path.replace('\\', '/').contains("/data/dao/") }
        assertTrue("DAO のソースが見つからない（検査できていない）", daos.isNotEmpty())
        val offenders = daos.filter { UNCONDITIONAL_DELETE.containsMatchIn(codeOf(it)) }.map { it.name }
        assertTrue(
            "記録をまとめて消すクエリを置かない決まり（AGENTS.md）に反している: " + offenders.joinToString(),
            offenders.isEmpty(),
        )
    }

    /** 上の検査が、書き方のちがいで条件なしの DELETE を見逃さないこと（Issue #125） */
    @Test
    fun `条件なしのDELETEは末尾にセミコロンがあっても見つける`() {
        val shouldCatch = listOf(
            "@Query(\"DELETE FROM weight\")",
            "@Query(\"DELETE FROM weight;\")",
            "@Query(\"DELETE FROM weight ;\")",
            "@Query(\"DELETE FROM weight; \")",
            "@Query(\"delete from `strength_set`;\")",
            "@Query(\"\"\"\n        DELETE FROM meal;\n    \"\"\")",
        )
        shouldCatch.forEach { code ->
            assertTrue("見逃している: $code", UNCONDITIONAL_DELETE.containsMatchIn(code))
        }
    }

    @Test
    fun `条件つきのDELETEは引っかけない`() {
        val shouldPass = listOf(
            "@Query(\"DELETE FROM weight WHERE id = :id\")",
            "@Query(\"DELETE FROM weight WHERE id = :id;\")",
            "@Query(\"DELETE FROM strength_set WHERE strengthId = :strengthId\")",
        )
        shouldPass.forEach { code ->
            assertFalse("条件つきなのに引っかけている: $code", UNCONDITIONAL_DELETE.containsMatchIn(code))
        }
    }

    private companion object {
        /**
         * "DELETE FROM meal" のように、テーブル名のすぐ後でクエリの文字列が終わっているもの（WHERE が無い）。
         * "DELETE FROM meal;" のように、最後にセミコロンが付いた書き方も同じく見つける。
         */
        val UNCONDITIONAL_DELETE = Regex("""delete\s+from\s+`?\w+`?\s*;?\s*"""", RegexOption.IGNORE_CASE)
    }

    @Test
    fun `すべての記録を消す関数を置いていない`() {
        val deleteAll = Regex("""fun\s+deleteAll\s*\(""")
        val offenders = mainSources.filter { deleteAll.containsMatchIn(codeOf(it)) }.map { it.name }
        assertTrue(
            "deleteAll を置かない決まり（AGENTS.md）に反している: " + offenders.joinToString(),
            offenders.isEmpty(),
        )
    }

    @Test
    fun `データ画面にすべての記録を削除するボタンが無い`() {
        val screen = mainSources.first { it.name == "DataScreen.kt" }
        assertTrue(
            "データ画面に「すべての記録を削除」が戻っている",
            "すべての記録を削除" !in codeOf(screen),
        )
    }
}
