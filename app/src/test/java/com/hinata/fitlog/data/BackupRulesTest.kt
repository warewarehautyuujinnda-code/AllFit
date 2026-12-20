package com.hinata.fitlog.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Document
import org.w3c.dom.Element

/**
 * 自宅のラズパイへの合言葉（X-FitLog-Token）を、スマホのバックアップに入れない決まりの検査（Issue #122）。
 *
 * 合言葉は SharedPreferences の fitlog_server_sync に入っている（[ServerSyncStore]）。
 * Android 12 以上は data_extraction_rules.xml、11 以下は backup_rules.xml で、このファイルだけを外している。
 * あとからファイル名や設定を変えて、合言葉がまたバックアップに入ってしまわないよう確かめる。
 * 記録（Room の DB）まで外してしまわないよう、include を書いていないこと（＝外したもの以外は全部入る）も確かめる。
 */
class BackupRulesTest {

    private val mainDir: File by lazy {
        val roots = listOf(File("src/main"), File("app/src/main"))
        val root = roots.firstOrNull { File(it, "AndroidManifest.xml").isFile }
        assertTrue(
            "main が見つからない（検査できていない）: " + roots.joinToString { it.absolutePath },
            root != null,
        )
        root!!
    }

    private fun parse(file: File): Document {
        assertTrue("ファイルが無い: ${file.path}", file.isFile)
        val factory = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
        return factory.newDocumentBuilder().parse(file)
    }

    private fun Document.elements(tag: String): List<Element> {
        val nodes = getElementsByTagName(tag)
        return (0 until nodes.length).map { nodes.item(it) as Element }
    }

    /** 合言葉の入ったファイルを外す行 */
    private fun Element.excludesTokenPrefs(): Boolean =
        getAttribute("domain") == "sharedpref" && getAttribute("path") == "$PREFS_NAME.xml"

    @Test
    fun `合言葉の保存先のファイル名が、バックアップの決まりと合っている`() {
        val store = File(mainDir, "java/com/hinata/fitlog/data/ServerSyncStore.kt").readText()
        assertTrue(
            "ServerSyncStore のファイル名が変わっている。data_extraction_rules.xml と backup_rules.xml も合わせること",
            Regex("""const val PREFS = "$PREFS_NAME"""").containsMatchIn(store),
        )
    }

    @Test
    fun `マニフェストが両方のバックアップの決まりを使っている`() {
        val app = parse(File(mainDir, "AndroidManifest.xml")).elements("application").single()
        assertEquals("@xml/data_extraction_rules", app.getAttributeNS(ANDROID_NS, "dataExtractionRules"))
        assertEquals("@xml/backup_rules", app.getAttributeNS(ANDROID_NS, "fullBackupContent"))
        // 記録のバックアップは残す（バックアップそのものを止めてはいない）
        assertEquals("true", app.getAttributeNS(ANDROID_NS, "allowBackup"))
    }

    @Test
    fun `Android 12 以上では、クラウドのバックアップと機種変更の引き継ぎの両方から合言葉を外している`() {
        val doc = parse(File(mainDir, "res/xml/data_extraction_rules.xml"))
        listOf("cloud-backup", "device-transfer").forEach { section ->
            val block = doc.elements(section).singleOrNull()
            assertTrue("$section が無い", block != null)
            val excludes = block!!.getElementsByTagName("exclude")
            val found = (0 until excludes.length).any { (excludes.item(it) as Element).excludesTokenPrefs() }
            assertTrue("$section で合言葉（$PREFS_NAME）を外していない", found)
        }
        assertTrue("include を書くと、書いていない記録がバックアップから外れてしまう", doc.elements("include").isEmpty())
    }

    @Test
    fun `Android 11 以下でも合言葉を外している`() {
        val doc = parse(File(mainDir, "res/xml/backup_rules.xml"))
        assertTrue(
            "backup_rules.xml で合言葉（$PREFS_NAME）を外していない",
            doc.elements("exclude").any { it.excludesTokenPrefs() },
        )
        assertTrue("include を書くと、書いていない記録がバックアップから外れてしまう", doc.elements("include").isEmpty())
    }

    private companion object {
        const val ANDROID_NS = "http://schemas.android.com/apk/res/android"
        const val PREFS_NAME = "fitlog_server_sync"
    }
}
