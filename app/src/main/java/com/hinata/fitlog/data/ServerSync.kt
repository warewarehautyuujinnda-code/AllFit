package com.hinata.fitlog.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.time.Instant
import java.time.OffsetDateTime
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * 体重・筋トレの記録の「写し」を、自宅のラズパイ（FitLog サーバー）へ送る。
 * あわせて、ラズパイから「今日のおすすめ」と Google Health の食事・運動の写しを取ってくる。
 *
 * - 端末の記録はそのまま残る。送れなくてもアプリの動作は何も変わらない。
 * - 毎回すべての記録（体重・筋トレ・セット・種目）を送る。サーバーは受け取るたびに丸ごと
 *   入れ替えるので、直した記録・消した記録もそのまま反映される。そのため「未送信」の印を
 *   Room に持たなくてよい（テーブルもマイグレーションも増やさない）。
 * - 自動で送るのは、Wi-Fi につながっていて、前回送れたときから中身が変わったときだけ。
 * - サーバーはインターネットに公開しない前提なので、家の外ではつながらずに静かに失敗する。
 * - 合言葉（X-FitLog-Token）を付けて話しかける前に、毎回、相手が本当に自宅のラズパイかを答え合わせする
 *   （[confirmHome]、Issue #122）。カフェなどの Wi-Fi に同じアドレスの機械がいても、記録も合言葉も渡さない。
 *   自動でも手動（「今すぐ送る」「更新」）でも同じ。確かめられなければ送らず、画面に一言出すだけにする。
 */
class ServerSync(
    private val context: Context,
    private val repository: FitLogRepository,
    private val store: ServerSyncStore,
    private val googleHealthStore: GoogleHealthStore,
) {
    /** 画面を開いた・閉じたが続いても、送信が重ならないようにする */
    private val mutex = Mutex()
    private val responseJson = Json { ignoreUnknownKeys = true }

    /**
     * 記録を送る。
     * @param manual 設定画面の「今すぐ送る」なら true。中身が変わっていなくても送る
     * @param requireWifi true なら Wi-Fi のときだけ送る
     * @return 結果の種類と、画面に出す文言
     */
    suspend fun sync(manual: Boolean, requireWifi: Boolean = !manual): SyncResult = withContext(Dispatchers.IO) {
        mutex.withLock {
            val settings = store.settings.value
            val base = ServerSyncRules.normalizeBase(settings.baseUrl)
            if (base == null || settings.token.isBlank()) {
                return@withLock SyncResult(SyncOutcome.SKIPPED, "送り先と合言葉が設定されていません")
            }
            if (requireWifi && !isOnWifi()) {
                return@withLock SyncResult(SyncOutcome.SKIPPED, "Wi-Fi ではないので送りませんでした")
            }

            val json = repository.exportForServer()
            val hash = ServerSyncRules.contentHash(json)
            if (!manual && hash == store.lastSentHash) {
                return@withLock SyncResult(SyncOutcome.UNCHANGED, "前回から変わっていないので送りませんでした")
            }

            try {
                confirmHome(base, settings.token, skipped = "送りませんでした")?.let { text ->
                    store.recordFailure(text)
                    return@withLock SyncResult(SyncOutcome.FAILED, text)
                }
                val (code, body) = post(ServerSyncRules.manualUrl(base), settings.token, json)
                val serverMessage = messageOf(body)
                if (code in 200..299) {
                    val text = serverMessage ?: "送りました"
                    store.recordSuccess(Instant.now().toString(), text, hash)
                    SyncResult(SyncOutcome.SENT, text)
                } else {
                    val text = "送れませんでした（HTTP $code）" + (serverMessage?.let { ": $it" } ?: "")
                    store.recordFailure(text)
                    SyncResult(SyncOutcome.FAILED, text)
                }
            } catch (e: IOException) {
                // つながらない・時間切れ・http が許可されていない（UnknownServiceException）など
                val text = "ラズパイにつながりませんでした（家の Wi-Fi にいるか、送り先が合っているか確かめてください）"
                store.recordFailure(text)
                SyncResult(SyncOutcome.FAILED, text)
            }
        }
    }

    /**
     * ラズパイから「今日のおすすめ」（judge.py の判定）を取ってきて、端末に保存する。
     * 取れなかったときは前に取れた判定をそのまま残す（家の外では、それを出し続ける）。
     * @param manual ホーム画面の「更新」なら true。Wi-Fi かどうかに関係なく取りに行く
     * @return 結果の文言
     */
    suspend fun fetchJudgment(manual: Boolean): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val settings = store.settings.value
            val base = ServerSyncRules.normalizeBase(settings.baseUrl)
            if (base == null || settings.token.isBlank()) {
                return@withLock "送り先と合言葉が設定されていません"
            }
            if (!manual && !isOnWifi()) {
                return@withLock "Wi-Fi ではないので取りに行きませんでした"
            }
            try {
                confirmHome(base, settings.token, skipped = "取りに行きませんでした")?.let { text ->
                    store.recordJudgmentFailure(text)
                    return@withLock text
                }
                val (code, body) = get(JudgmentRules.judgmentUrl(base), settings.token)
                if (code in 200..299) {
                    JudgmentRules.extractJudgment(body).fold(
                        onSuccess = { judgmentJson ->
                            store.saveJudgment(judgmentJson, OffsetDateTime.now().toString())
                            "今日のおすすめを更新しました"
                        },
                        onFailure = { e ->
                            val text = e.message ?: "判定の形が読めませんでした"
                            store.recordJudgmentFailure(text)
                            text
                        },
                    )
                } else {
                    val text = when (code) {
                        // サーバーが古い（v7 以前）と、この口がまだ無い
                        404 -> "ラズパイが今日のおすすめに対応していません（fitlog-server を v8 にしてください）"
                        else -> "取れませんでした（HTTP $code）" + (JudgmentRules.messageOf(body)?.let { ": $it" } ?: "")
                    }
                    store.recordJudgmentFailure(text)
                    text
                }
            } catch (e: IOException) {
                val text = "ラズパイにつながりませんでした（家の Wi-Fi で開くと更新されます）"
                store.recordJudgmentFailure(text)
                text
            }
        }
    }

    /**
     * ラズパイから Google Health の食事・運動の写しを取ってきて、端末に保存する。
     * 頼むときは「直近の分を Google Health から取り直してから返して」と添える（refresh=1）。
     * ラズパイは3時間おきにしか取りに行かないので、こうしないと記録したばかりの食事が出ない。
     * 取れなかったときは前に取れた写しをそのまま残す（家の外では、それを出し続ける）。
     * @param manual 「更新」を押したときなら true。Wi-Fi かどうかに関係なく取りに行く
     * @return 結果の文言
     */
    suspend fun fetchGoogleHealth(manual: Boolean): String = withContext(Dispatchers.IO) {
        mutex.withLock {
            val settings = store.settings.value
            val base = ServerSyncRules.normalizeBase(settings.baseUrl)
            if (base == null || settings.token.isBlank()) {
                return@withLock "送り先と合言葉が設定されていません"
            }
            if (!manual && !isOnWifi()) {
                return@withLock "Wi-Fi ではないので取りに行きませんでした"
            }
            try {
                confirmHome(base, settings.token, skipped = "取りに行きませんでした")?.let { text ->
                    googleHealthStore.recordMessage(text)
                    return@withLock text
                }
                val (code, body) = get(
                    GoogleHealthRules.url(base, refresh = true),
                    settings.token,
                    readTimeoutMs = GOOGLE_HEALTH_READ_TIMEOUT_MS,
                )
                if (code in 200..299) {
                    GoogleHealthRules.parse(body).fold(
                        onSuccess = { response ->
                            // 取り直しに失敗しても、ラズパイにある分は取れている。失敗のときだけ一言残す
                            val note = if (response.refreshFailed) {
                                response.refreshMessage ?: "ラズパイが Google Health から取り直せませんでした（前に取れた分を出しています）"
                            } else {
                                null
                            }
                            googleHealthStore.save(
                                CachedGoogleHealth(
                                    server = base,
                                    fetchedAt = OffsetDateTime.now().toString(),
                                    data = response.data,
                                ),
                                message = note,
                            )
                            note ?: "Google Health の食事・ランを更新しました"
                        },
                        onFailure = { e ->
                            val text = e.message ?: "Google Health の記録の形が読めませんでした"
                            googleHealthStore.recordMessage(text)
                            text
                        },
                    )
                } else {
                    val text = when (code) {
                        // サーバーが古い（v8 以前）と、この口がまだ無い
                        404 -> "ラズパイが Google Health の受け渡しに対応していません（fitlog-server を v9 にしてください）"
                        else -> "Google Health の記録を取れませんでした（HTTP $code）" +
                            (JudgmentRules.messageOf(body)?.let { ": $it" } ?: "")
                    }
                    googleHealthStore.recordMessage(text)
                    text
                }
            } catch (e: IOException) {
                val text = "ラズパイにつながりませんでした（家の Wi-Fi で開くと更新されます）"
                googleHealthStore.recordMessage(text)
                text
            }
        }
    }

    /**
     * 相手が本当に自宅のラズパイかを、合言葉を送らずに確かめる（Issue #122）。
     *
     * 1. 毎回ちがう乱数（問題）を作り、合言葉を付けずに GET /api/hello?nonce=… で送る
     * 2. ラズパイは合言葉を鍵にした HMAC（答え）を返す。合言葉を知らない機械には作れない
     * 3. アプリも同じ計算をして、答えが合ったときだけ本番の通信（合言葉つき）をする
     *
     * ラズパイが古い（v10 以前でこの口が無い）・別の機械が答えた・答えが合わないときは送らない。
     * @param skipped 確かめられなかったときの一言に入れる「何をしなかったか」
     * @return 確かめられたら null。だめなら画面に出す一言
     * @throws IOException つながらない・時間切れ（呼び出し側で「つながりませんでした」にする）
     */
    private fun confirmHome(base: String, token: String, skipped: String): String? {
        val nonce = ServerSyncRules.newNonce()
        val (code, body) = get(ServerSyncRules.helloUrl(base, nonce), token = null, readTimeoutMs = HELLO_READ_TIMEOUT_MS)
        return ServerSyncRules.homeCheckMessage(ServerSyncRules.checkHello(code, body, token, nonce), skipped)
    }

    private fun isOnWifi(): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI)
    }

    /** JSON を POST して、(HTTPの番号, 返ってきた本文) を返す */
    private fun post(url: String, token: String, json: String): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = READ_TIMEOUT_MS
            conn.doOutput = true
            // 合言葉を持たせたまま、確かめていない別の場所へ転送されないようにする
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Content-Type", "application/json; charset=utf-8")
            conn.setRequestProperty("X-FitLog-Token", token)
            conn.outputStream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            conn.disconnect()
        }
    }

    /**
     * GET して、(HTTPの番号, 返ってきた本文) を返す。
     * @param token 合言葉。null なら付けない（答え合わせの [confirmHome] は合言葉を送らない）
     */
    private fun get(url: String, token: String?, readTimeoutMs: Int = READ_TIMEOUT_MS): Pair<Int, String> {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.connectTimeout = CONNECT_TIMEOUT_MS
            conn.readTimeout = readTimeoutMs
            // 合言葉を持たせたまま、確かめていない別の場所へ転送されないようにする
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("Accept", "application/json")
            if (token != null) conn.setRequestProperty("X-FitLog-Token", token)
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() }.orEmpty()
            return code to body
        } finally {
            conn.disconnect()
        }
    }

    /** サーバーの返事 {"ok": ..., "message": "..."} から message を取り出す。読めなければ null */
    private fun messageOf(body: String): String? = runCatching {
        responseJson.parseToJsonElement(body).jsonObject["message"]?.jsonPrimitive?.content
    }.getOrNull()

    private companion object {
        /** 家の外ではすぐあきらめるよう、つなぐまでの待ち時間は短くする */
        const val CONNECT_TIMEOUT_MS = 3_000
        const val READ_TIMEOUT_MS = 20_000

        /** 答え合わせはラズパイが計算するだけなので、すぐ返ってくる */
        const val HELLO_READ_TIMEOUT_MS = 5_000

        /**
         * Google Health の写しは、ラズパイがその場で Google Health から取り直してから返すので長めに待つ。
         * ふだんは数秒だが、Google が混んでいるとラズパイ側のやり直しで40〜50秒かかることがある。
         */
        const val GOOGLE_HEALTH_READ_TIMEOUT_MS = 60_000
    }
}
