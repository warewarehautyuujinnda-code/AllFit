package com.hinata.fitlog.data

import android.content.Context
import androidx.core.content.edit
import com.hinata.fitlog.domain.InputDraft
import com.hinata.fitlog.domain.isDraftFresh
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

/**
 * セット入力画面の途中の内容を、種目ごとに残しておく場所。
 * まだ記録ではないので、Room にも書き出しJSONにも入れない。
 */
class InputDraftStore(context: Context) {
    @Serializable
    private data class Saved(val savedAtMs: Long, val draft: InputDraft)

    private val prefs = context.getSharedPreferences("fitlog_input_drafts", Context.MODE_PRIVATE)
    private val json = Json { ignoreUnknownKeys = true }

    fun load(ex: String): InputDraft? {
        val text = prefs.getString(ex, null) ?: return null
        val saved = runCatching { json.decodeFromString(Saved.serializer(), text) }.getOrNull()
        return saved?.takeIf { isDraftFresh(it.savedAtMs, System.currentTimeMillis()) && it.draft.sets.isNotEmpty() }?.draft
    }

    /** @param draft null なら、その種目の途中の内容を消す */
    fun save(ex: String, draft: InputDraft?) = prefs.edit {
        if (draft == null) {
            remove(ex)
        } else {
            putString(ex, json.encodeToString(Saved.serializer(), Saved(System.currentTimeMillis(), draft)))
        }
    }
}
