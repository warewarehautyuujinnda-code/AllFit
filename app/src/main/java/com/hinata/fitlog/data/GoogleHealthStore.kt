package com.hinata.fitlog.data

import android.content.Context
import android.util.AtomicFile
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * ラズパイから取ってきた Google Health の食事・運動の写しの保存先。
 *
 * - 家の外（ジムなど）でも食事タブ・ランニングタブに出せるよう、最後に取れた内容を端末に残す。
 * - 記録ではなくラズパイ（＝ Google Health）の写しなので、Room には載せず、
 *   書き出しJSON（FitLogBackup）にも入れない（「今日のおすすめ」と同じ扱い）。正は Google Health。
 * - 1年分で数百KBになりうるので、SharedPreferences ではなくファイルに置く。
 *   書きかけで壊れないよう [AtomicFile] で丸ごと入れ替える。
 */
class GoogleHealthStore(context: Context, scope: CoroutineScope) {
    private val file = AtomicFile(File(context.filesDir, FILE_NAME))

    private val _cache = MutableStateFlow<CachedGoogleHealth?>(null)

    /** 最後に取れた写し。どのラズパイから取ったかも持つ（[GoogleHealthRules.visibleData] で絞って出す） */
    val cache: StateFlow<CachedGoogleHealth?> = _cache.asStateFlow()

    private val _message = MutableStateFlow<String?>(null)

    /** 最後に取りに行ったときの結果（失敗したときなど）。アプリを閉じれば消える */
    val message: StateFlow<String?> = _message.asStateFlow()

    init {
        // 起動を待たせないよう、読み込みは裏で行う
        scope.launch(Dispatchers.IO) {
            val loaded = runCatching { String(file.readFully(), Charsets.UTF_8) }
                .getOrNull()
                ?.let(GoogleHealthRules::decodeCache)
            // 読み込みの前に新しい写しが取れていたら、そちらを残す
            if (loaded != null) _cache.compareAndSet(null, loaded)
        }
    }

    suspend fun save(cache: CachedGoogleHealth, message: String? = null) = withContext(Dispatchers.IO) {
        val bytes = GoogleHealthRules.encodeCache(cache).toByteArray(Charsets.UTF_8)
        val out = file.startWrite()
        try {
            out.write(bytes)
            file.finishWrite(out)
        } catch (e: Exception) {
            file.failWrite(out)
            throw e
        }
        _cache.value = cache
        _message.value = message
    }

    fun recordMessage(message: String?) {
        _message.value = message
    }

    private companion object {
        const val FILE_NAME = "google_health_cache.json"
    }
}
