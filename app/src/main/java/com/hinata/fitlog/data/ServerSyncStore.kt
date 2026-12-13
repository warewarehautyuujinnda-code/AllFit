package com.hinata.fitlog.data

import android.content.Context
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** 自宅サーバー（ラズパイ）の送り先と合言葉 */
data class ServerSettings(
    /** 送り先。保存するときに "http://192.168.11.6:5001" の形にそろえてある */
    val baseUrl: String = "",
    /** 合言葉（APIトークン）。ラズパイの secrets/api_token.txt と同じもの */
    val token: String = "",
) {
    val isConfigured: Boolean
        get() = baseUrl.isNotBlank() && token.isNotBlank()
}

/** 最後に送ろうとしたときの結果。設定画面に出すためだけに使う */
data class ServerSyncStatus(
    /** 最後に送れた日時（ISO-8601・UTC）。一度も送れていなければ null */
    val lastSuccessAt: String? = null,
    /** 最後に試したときの結果の文言 */
    val lastMessage: String? = null,
)

/**
 * 自宅サーバーへ送るための設定と、送った結果の保存先。
 * 記録ではなく設定値なので Room には載せず SharedPreferences に置く（WeightGoalStore と同じ方針）。
 *
 * 書き出しJSON（FitLogBackup）には入れない。合言葉をバックアップファイルに残さないため。
 */
class ServerSyncStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _settings = MutableStateFlow(
        ServerSettings(
            baseUrl = prefs.getString(KEY_URL, null).orEmpty(),
            token = prefs.getString(KEY_TOKEN, null).orEmpty(),
        )
    )
    val settings: StateFlow<ServerSettings> = _settings.asStateFlow()

    private val _status = MutableStateFlow(
        ServerSyncStatus(
            lastSuccessAt = prefs.getString(KEY_LAST_SUCCESS, null),
            lastMessage = prefs.getString(KEY_LAST_MESSAGE, null),
        )
    )
    val status: StateFlow<ServerSyncStatus> = _status.asStateFlow()

    private val _judgment = MutableStateFlow(
        prefs.getString(KEY_JUDGMENT_JSON, null)?.let { json ->
            CachedJudgment(json = json, fetchedAt = prefs.getString(KEY_JUDGMENT_FETCHED_AT, null).orEmpty())
        }
    )

    /**
     * 最後にラズパイから取れた「今日のおすすめ」。家の外（ジムなど）でもホーム画面に出せるよう保存しておく。
     * ラズパイの判定の写しであって記録ではないので、書き出しJSON（FitLogBackup）には入れない。
     */
    val judgment: StateFlow<CachedJudgment?> = _judgment.asStateFlow()

    private val _judgmentMessage = MutableStateFlow<String?>(null)

    /** 最後に「今日のおすすめ」を取りに行ったときの結果（失敗したときだけ入る）。アプリを閉じれば消える */
    val judgmentMessage: StateFlow<String?> = _judgmentMessage.asStateFlow()

    fun saveJudgment(json: String, fetchedAt: String) {
        prefs.edit {
            putString(KEY_JUDGMENT_JSON, json)
            putString(KEY_JUDGMENT_FETCHED_AT, fetchedAt)
        }
        _judgment.value = CachedJudgment(json, fetchedAt)
        _judgmentMessage.value = null
    }

    fun recordJudgmentFailure(message: String) {
        _judgmentMessage.value = message
    }

    /** 最後に送れた中身の指紋（[ServerSyncRules.contentHash]）。同じ中身なら自動ではもう送らない */
    val lastSentHash: String?
        get() = prefs.getString(KEY_LAST_HASH, null)

    /**
     * 送り先と合言葉を保存する。送り先が変わったら次は必ず送るよう、指紋は消しておく。
     * 送り先が変わったときは、前のサーバーの「今日のおすすめ」も消す（別のサーバーの判定を出し続けないため）。
     */
    fun saveSettings(baseUrl: String, token: String) {
        val serverChanged = baseUrl != _settings.value.baseUrl
        prefs.edit {
            putString(KEY_URL, baseUrl)
            putString(KEY_TOKEN, token)
            remove(KEY_LAST_HASH)
            if (serverChanged) {
                remove(KEY_JUDGMENT_JSON)
                remove(KEY_JUDGMENT_FETCHED_AT)
            }
        }
        _settings.value = ServerSettings(baseUrl, token)
        if (serverChanged) {
            _judgment.value = null
            _judgmentMessage.value = null
        }
    }

    fun recordSuccess(at: String, message: String, hash: String) {
        prefs.edit {
            putString(KEY_LAST_SUCCESS, at)
            putString(KEY_LAST_MESSAGE, message)
            putString(KEY_LAST_HASH, hash)
        }
        _status.value = ServerSyncStatus(lastSuccessAt = at, lastMessage = message)
    }

    fun recordFailure(message: String) {
        prefs.edit { putString(KEY_LAST_MESSAGE, message) }
        _status.value = _status.value.copy(lastMessage = message)
    }

    private companion object {
        // 目標体重などの設定（fitlog_settings）とは別のファイルにして、キーがぶつからないようにする
        const val PREFS = "fitlog_server_sync"
        const val KEY_URL = "base_url"
        const val KEY_TOKEN = "token"
        const val KEY_LAST_SUCCESS = "last_success_at"
        const val KEY_LAST_MESSAGE = "last_message"
        const val KEY_LAST_HASH = "last_sent_hash"
        const val KEY_JUDGMENT_JSON = "judgment_json"
        const val KEY_JUDGMENT_FETCHED_AT = "judgment_fetched_at"
    }
}
