package com.hinata.fitlog.data

import android.content.Context
import androidx.core.content.edit
import java.time.Instant
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class AutoBackupState(
    /** 自動で書き出すフォルダ（SAF のツリー URI）。選んでいなければ null */
    val folderUri: String? = null,
    /** 最後に書き出せた日時。手動の書き出しも含む */
    val lastSuccessAt: Instant? = null,
    /** 最後の自動バックアップが失敗していれば、その理由 */
    val error: String? = null,
)

/** 自動バックアップの設定と結果の保存先。記録ではないので Room にも書き出しJSONにも入れない */
class AutoBackupStore(context: Context) {
    private val prefs = context.getSharedPreferences("fitlog_auto_backup", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(
        AutoBackupState(
            folderUri = prefs.getString(KEY_FOLDER, null),
            lastSuccessAt = prefs.getString(KEY_LAST_SUCCESS, null)
                ?.let { runCatching { Instant.parse(it) }.getOrNull() },
            error = prefs.getString(KEY_ERROR, null),
        )
    )
    val state: StateFlow<AutoBackupState> = _state.asStateFlow()

    fun setFolder(uri: String?) = save(_state.value.copy(folderUri = uri, error = null))
    fun recordSuccess(at: Instant) = save(_state.value.copy(lastSuccessAt = at, error = null))
    fun recordFailure(message: String) = save(_state.value.copy(error = message))

    private fun save(state: AutoBackupState) {
        prefs.edit {
            putString(KEY_FOLDER, state.folderUri)
            putString(KEY_LAST_SUCCESS, state.lastSuccessAt?.toString())
            putString(KEY_ERROR, state.error)
        }
        _state.value = state
    }

    private companion object {
        const val KEY_FOLDER = "folder_uri"
        const val KEY_LAST_SUCCESS = "last_success_at"
        const val KEY_ERROR = "error"
    }
}
