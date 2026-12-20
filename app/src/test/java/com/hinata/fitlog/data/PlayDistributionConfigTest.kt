package com.hinata.fitlog.data

import java.io.File
import javax.xml.parsers.DocumentBuilderFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Google Play 内部テスト自動配信と試用ビルド（preview）の安全ルール検査（Issue #130）。
 *
 * - 一般公開（production 等）に誤ってアップロードしないよう、ワークフローの配信先が
 *   internal トラックに固定されていることを確かめる。
 * - 単体テストを通してからビルド・配信する順番になっていることを確かめる。
 * - 署名鍵の一時ファイルを毎回削除するステップが残っていることを確かめる。
 * - 試用ビルド（preview）が本番アプリ（com.hinata.fitlog）と別パッケージ・別アプリ名で
 *   共存できることを確かめる。
 */
class PlayDistributionConfigTest {

    private val repoRoot: File by lazy {
        val candidates = listOf(File(".."), File("."))
        val root = candidates.firstOrNull {
            File(it, "app/build.gradle.kts").isFile &&
                File(it, ".github/workflows/build-apk.yml").isFile
        }
        assertTrue(
            "リポジトリのルートが見つからない: " + candidates.joinToString { it.absolutePath },
            root != null,
        )
        root!!
    }

    @Test
    fun `Google Play の自動アップロード先は内部テスト（internal）に固定している`() {
        val workflow = File(repoRoot, ".github/workflows/build-apk.yml").readText()
        assertTrue(
            "r0adkll/upload-google-play の呼び出しが見つからない",
            workflow.contains("uses: r0adkll/upload-google-play@v1"),
        )
        assertTrue(
            "track: internal が指定されていない",
            Regex("""(?m)^\s*track:\s*internal\s*$""").containsMatchIn(workflow),
        )
        assertFalse(
            "本番（production）トラックへの配信が書かれている。個人アプリなので一般公開しないこと",
            Regex("""(?m)^\s*tracks?:\s*.*production""").containsMatchIn(workflow),
        )
    }

    @Test
    fun `Play 向け AAB のビルドと配信は単体テストより後に実行し、一時復元した署名鍵は必ず削除する`() {
        val workflow = File(repoRoot, ".github/workflows/build-apk.yml").readText()
        val testIdx = workflow.indexOf("./gradlew testDebugUnitTest")
        val bundleIdx = workflow.indexOf("./gradlew bundleRelease")
        val uploadIdx = workflow.indexOf("uses: r0adkll/upload-google-play@v1")

        assertTrue("testDebugUnitTest が見つからない", testIdx >= 0)
        assertTrue("bundleRelease が見つからない", bundleIdx > testIdx)
        assertTrue("upload-google-play が見つからない", uploadIdx > bundleIdx)
        assertTrue(
            "一時復元した play-upload.jks を always() で削除するステップが無い",
            workflow.contains("if: always()") && workflow.contains("rm -f \"\$RUNNER_TEMP/play-upload.jks\""),
        )
    }

    @Test
    fun `Gradle 設定は Play 署名と versionCode を環境変数から受け取り、preview を別パッケージにしている`() {
        val gradle = File(repoRoot, "app/build.gradle.kts").readText()
        listOf(
            "PLAY_VERSION_CODE",
            "PLAY_KEYSTORE_PATH",
            "PLAY_KEYSTORE_PASSWORD",
            "PLAY_KEY_ALIAS",
            "PLAY_KEY_PASSWORD",
        ).forEach { envName ->
            assertTrue("app/build.gradle.kts で $envName を読んでいない", gradle.contains(envName))
        }
        assertTrue(
            "preview ビルドタイプに applicationIdSuffix = \".preview\" が無い",
            gradle.contains("""applicationIdSuffix = ".preview""""),
        )
    }

    @Test
    fun `preview ビルドは本番とホーム画面で見分けられる別のアプリ名を持つ`() {
        val mainStrings = readAppName(File(repoRoot, "app/src/main/res/values/strings.xml"))
        val previewStrings = readAppName(File(repoRoot, "app/src/preview/res/values/strings.xml"))
        assertEquals("FitLog", mainStrings)
        assertTrue("preview の app_name が空", previewStrings.isNotBlank())
        assertFalse(
            "preview の app_name が本番と同じでは見分けがつかない",
            previewStrings == mainStrings,
        )
    }

    private fun readAppName(file: File): String {
        assertTrue("strings.xml が無い: ${file.path}", file.isFile)
        val doc = DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(file)
        val nodes = doc.getElementsByTagName("string")
        for (i in 0 until nodes.length) {
            val item = nodes.item(i)
            val nameAttr = item.attributes?.getNamedItem("name")?.nodeValue
            if (nameAttr == "app_name") {
                return item.textContent.trim()
            }
        }
        throw AssertionError("app_name が見つからない: ${file.path}")
    }
}
