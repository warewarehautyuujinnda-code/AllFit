package com.hinata.fitlog.data

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 合言葉を送る前の「相手は本当に自宅のラズパイか」の答え合わせの結果（Issue #122）。
 * [ServerSyncRules.checkHello] が返す。
 */
enum class HomeCheck {
    /** 合言葉を知っている相手だと確かめられた。合言葉を送ってよい */
    VERIFIED,

    /** 答えは返ってきたが合わない。合言葉が違うか、別の機械が答えている */
    WRONG_ANSWER,

    /** 答えが返ってこない。ラズパイの fitlog-server が古い（v10 以前）か、同じアドレスの別の機械 */
    NO_ANSWER,
}

/** 記録の写しを送ろうとした結果の種類。[ServerSync.sync] が返す */
enum class SyncOutcome {
    /** 送れた */
    SENT,

    /** 前回送れたときから変わっていないので、送る必要が無かった */
    UNCHANGED,

    /** 送り先が未設定、または Wi-Fi ではないので、送ろうとしなかった */
    SKIPPED,

    /** 送ろうとしたが送れなかった */
    FAILED,
}

/** @param message 画面に出す文言 */
data class SyncResult(val outcome: SyncOutcome, val message: String)

/**
 * 自宅サーバー（ラズパイ）へ送るときの、Android に依存しない決まりごと。
 * JVM の単体テスト（ServerSyncRulesTest）でそのまま確かめられるように、ここにまとめてある。
 */
object ServerSyncRules {

    /**
     * 答え合わせの問題に付ける前置き。ラズパイ側（fitlog-server v11 の server.py の HELLO_PREFIX）と同じにする。
     * 前置きを付けておくと、この答えをほかの用途に使い回せない。
     */
    const val HELLO_PREFIX = "fitlog-hello-v1:"

    private val responseJson = Json { ignoreUnknownKeys = true }
    private val secureRandom = SecureRandom()

    /** 答え合わせを頼む口（GET /api/hello、fitlog-server v11 から）。合言葉は付けない */
    fun helloUrl(base: String, nonce: String): String = "${base.trimEnd('/')}/api/hello?nonce=$nonce"

    /** 答え合わせの問題。毎回ちがう 32 バイトの乱数を、16進の64文字にする */
    fun newNonce(): String {
        val bytes = ByteArray(32)
        secureRandom.nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    /**
     * 問題 [nonce] に対する正しい答え。合言葉を鍵にした HMAC-SHA256（16進・小文字）。
     * 合言葉を知っている相手（自宅のラズパイ）だけが作れる。答えから合言葉を逆算することはできない。
     */
    fun helloProof(token: String, nonce: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(token.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        return mac.doFinal((HELLO_PREFIX + nonce).toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
    }

    /**
     * ラズパイの返事（HTTPの番号と本文 {"ok": true, "proof": "..."}）を答え合わせする。
     * 古いラズパイ・別の機械（404 や 401、JSON でない返事、proof が無い）は [HomeCheck.NO_ANSWER]。
     */
    fun checkHello(code: Int, body: String, token: String, nonce: String): HomeCheck {
        if (code !in 200..299) return HomeCheck.NO_ANSWER
        val proof = runCatching {
            responseJson.parseToJsonElement(body).jsonObject["proof"]?.jsonPrimitive?.contentOrNull
        }.getOrNull()?.trim()?.lowercase()
        if (proof.isNullOrEmpty()) return HomeCheck.NO_ANSWER
        val expected = helloProof(token, nonce)
        // 1文字ずつ比べて途中でやめると、かかった時間から答えを当てられうるので、必ず全部比べる
        val same = MessageDigest.isEqual(
            proof.toByteArray(Charsets.UTF_8),
            expected.toByteArray(Charsets.UTF_8),
        )
        return if (same) HomeCheck.VERIFIED else HomeCheck.WRONG_ANSWER
    }

    /**
     * 答え合わせできなかったときに画面に出す一言。
     * @param skipped 何をしなかったか（「送りませんでした」「取りに行きませんでした」）
     */
    fun homeCheckMessage(check: HomeCheck, skipped: String): String? = when (check) {
        HomeCheck.VERIFIED -> null
        HomeCheck.WRONG_ANSWER ->
            "自宅のラズパイだと確かめられなかったので、$skipped（合言葉がラズパイと合っていないか、家の Wi-Fi ではありません）"
        HomeCheck.NO_ANSWER ->
            "自宅のラズパイだと確かめられなかったので、$skipped（ラズパイの fitlog-server が v11 より古いか、家の Wi-Fi ではありません）"
    }

    /**
     * 入力された送り先を「http://IP:ポート」の形にそろえる。
     * "192.168.11.6:5001" のように http:// を省いても通るようにし、前後の空白と末尾の / は取る。
     * 何も入っていなければ null。
     */
    fun normalizeBase(input: String): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
    }

    /**
     * 「今日のおすすめ」を取りに行ってよいか。ラズパイに今の記録がそろっているときだけ true。
     * 今日の記録が抜けた判定を、今日の分として出さないため（Issue #123）。
     */
    fun canFetchJudgment(outcome: SyncOutcome): Boolean =
        outcome == SyncOutcome.SENT || outcome == SyncOutcome.UNCHANGED

    /** 記録を送れず、おすすめを取り直さなかったときにホームへ出す一言。送ろうとしていなければ null */
    fun judgmentSkippedMessage(result: SyncResult): String? =
        if (result.outcome == SyncOutcome.FAILED) {
            "今日の記録をまだ送れていないので、おすすめは更新していません。${result.message}"
        } else {
            null
        }

    /** 記録を送る先（サーバーの POST /api/manual） */
    fun manualUrl(base: String): String = "${base.trimEnd('/')}/api/manual"

    /**
     * 送る中身の指紋（SHA-256 の16進）。前回送れた中身と同じなら、自動ではもう一度送らないために使う。
     */
    fun contentHash(json: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(json.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
