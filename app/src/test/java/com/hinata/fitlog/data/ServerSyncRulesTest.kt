package com.hinata.fitlog.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ServerSyncRulesTest {

    @Test
    fun `http を省いて入力しても付けてそろえる`() {
        assertEquals("http://192.168.11.6:5001", ServerSyncRules.normalizeBase("192.168.11.6:5001"))
    }

    @Test
    fun `前後の空白と末尾のスラッシュは取る`() {
        assertEquals("http://192.168.11.6:5001", ServerSyncRules.normalizeBase("  http://192.168.11.6:5001/ "))
    }

    @Test
    fun `何も入っていなければ null`() {
        assertNull(ServerSyncRules.normalizeBase("   "))
    }

    @Test
    fun `送り先は api_manual`() {
        assertEquals(
            "http://192.168.11.6:5001/api/manual",
            ServerSyncRules.manualUrl("http://192.168.11.6:5001/"),
        )
    }

    // ----- 送れなかった日のおすすめ（Issue #123） -----

    @Test
    fun `おすすめを取りに行くのは、送れたときと変わっていないときだけ`() {
        val allowed = SyncOutcome.entries.filter(ServerSyncRules::canFetchJudgment)
        assertEquals(listOf(SyncOutcome.SENT, SyncOutcome.UNCHANGED), allowed)
    }

    @Test
    fun `送れなかったときだけ、理由を添えて知らせる`() {
        val failed = ServerSyncRules.judgmentSkippedMessage(SyncResult(SyncOutcome.FAILED, "つながりませんでした"))
        assertTrue(failed.orEmpty(), failed!!.contains("まだ送れていない") && failed.contains("つながりませんでした"))
        assertNull(ServerSyncRules.judgmentSkippedMessage(SyncResult(SyncOutcome.SKIPPED, "Wi-Fi ではない")))
    }

    // ----- 自宅のラズパイかの答え合わせ（Issue #122） -----

    @Test
    fun `答え合わせを頼む口は api_hello で、合言葉はURLに入れない`() {
        assertEquals(
            "http://192.168.11.6:5001/api/hello?nonce=abc123",
            ServerSyncRules.helloUrl("http://192.168.11.6:5001/", "abc123"),
        )
    }

    @Test
    fun `問題は16進の64文字で、毎回ちがう`() {
        val a = ServerSyncRules.newNonce()
        val b = ServerSyncRules.newNonce()
        assertTrue(a, Regex("^[0-9a-f]{64}$").matches(a))
        assertNotEquals(a, b)
    }

    @Test
    fun `答えはラズパイ（Python の hmac）と同じ計算になる`() {
        // ラズパイ側で次のように計算した値:
        // hmac.new(b"test-token", b"fitlog-hello-v1:" + nonce.encode(), hashlib.sha256).hexdigest()
        assertEquals(
            "86485daac9e046bdb1c4dbe97d3a565730068b4df8c447c126bf31d2f10212a9",
            ServerSyncRules.helloProof("test-token", NONCE),
        )
        assertEquals(
            "d7096189cf8d4cdf6b9b81ce31c2dcf74750b1a829fc8f7346a83b18d8b211b7",
            ServerSyncRules.helloProof(
                "a1b2c3d4e5f60718",
                "ffeeddccbbaa99887766554433221100ffeeddccbbaa99887766554433221100",
            ),
        )
    }

    @Test
    fun `正しい答えが返ってきたときだけ確かめられたことにする`() {
        val proof = ServerSyncRules.helloProof(TOKEN, NONCE)
        assertEquals(
            HomeCheck.VERIFIED,
            ServerSyncRules.checkHello(200, """{"ok": true, "proof": "$proof", "hello_version": 1}""", TOKEN, NONCE),
        )
        // 大文字で返されても同じ答えとみなす
        assertEquals(
            HomeCheck.VERIFIED,
            ServerSyncRules.checkHello(200, """{"ok": true, "proof": "${proof.uppercase()}"}""", TOKEN, NONCE),
        )
    }

    @Test
    fun `合言葉が違う・別の問題の答えなら合わない`() {
        val otherTokenProof = ServerSyncRules.helloProof("other-token", NONCE)
        assertEquals(
            HomeCheck.WRONG_ANSWER,
            ServerSyncRules.checkHello(200, """{"ok": true, "proof": "$otherTokenProof"}""", TOKEN, NONCE),
        )
        // 前に見た答えを使い回しても、問題が毎回ちがうので合わない
        val oldProof = ServerSyncRules.helloProof(TOKEN, "0".repeat(64))
        assertEquals(
            HomeCheck.WRONG_ANSWER,
            ServerSyncRules.checkHello(200, """{"ok": true, "proof": "$oldProof"}""", TOKEN, NONCE),
        )
    }

    @Test
    fun `古いラズパイや別の機械の返事は、答えが無いとみなす`() {
        val noAnswers = listOf(
            404 to """{"message": "Not Found"}""", // v10 以前のラズパイ（この口が無い）
            401 to """{"ok": false}""",
            500 to "",
            200 to "<html>router admin</html>", // 同じアドレスのルーターや別の機械
            200 to """{"ok": true}""", // proof が無い
            200 to """{"ok": true, "proof": null}""",
            200 to """{"ok": true, "proof": ""}""",
            200 to """{"ok": true, "proof": {"x": 1}}""",
        )
        noAnswers.forEach { (code, body) ->
            assertEquals("$code $body", HomeCheck.NO_ANSWER, ServerSyncRules.checkHello(code, body, TOKEN, NONCE))
        }
    }

    @Test
    fun `確かめられなかったときだけ一言を出す`() {
        assertNull(ServerSyncRules.homeCheckMessage(HomeCheck.VERIFIED, "送りませんでした"))
        val wrong = ServerSyncRules.homeCheckMessage(HomeCheck.WRONG_ANSWER, "送りませんでした")!!
        assertTrue(wrong, wrong.contains("送りませんでした") && wrong.contains("合言葉"))
        val none = ServerSyncRules.homeCheckMessage(HomeCheck.NO_ANSWER, "取りに行きませんでした")!!
        assertTrue(none, none.contains("取りに行きませんでした") && none.contains("v11"))
    }

    @Test
    fun `同じ中身なら同じ指紋、違えば違う指紋`() {
        val a = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.2}]}""")
        val b = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.2}]}""")
        val c = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.3}]}""")
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertEquals(64, a.length)
    }

    private companion object {
        const val TOKEN = "test-token"
        const val NONCE = "00112233445566778899aabbccddeeff00112233445566778899aabbccddeeff"
    }
}
