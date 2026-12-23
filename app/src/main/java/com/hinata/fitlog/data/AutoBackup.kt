package com.hinata.fitlog.data

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import com.hinata.fitlog.domain.isBackupDue
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

/**
 * 選んだフォルダへ、週1回、全記録を JSON で書き出す（FR-11）。
 *
 * アプリを開いたときに時期が来ていれば動く。毎日開くアプリなので、裏で起こす仕組みは持たない。
 * 毎回新しいファイルを作り、古いバックアップは消さない。
 */
class AutoBackup(
    private val context: Context,
    private val repository: FitLogRepository,
    private val store: AutoBackupStore,
) {
    /** アプリを続けて開き直しても、二重に書き出さないようにする */
    private val mutex = Mutex()

    suspend fun runIfDue() = mutex.withLock {
        val state = store.state.value
        val folder = state.folderUri ?: return@withLock
        if (!isBackupDue(state.lastSuccessAt, Instant.now())) return@withLock
        try {
            write(Uri.parse(folder))
            store.recordSuccess(Instant.now())
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            // フォルダが消えた・許可が外れたなど。黙って止まらないよう、データタブに出す
            store.recordFailure("書き出せませんでした。フォルダを選び直してください（${e.message ?: e::class.java.simpleName}）")
        }
    }

    private suspend fun write(tree: Uri) = withContext(Dispatchers.IO) {
        val json = repository.exportToJson()
        val resolver = context.contentResolver
        val folder = DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree))
        val name = "fitlog-auto-${LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)}.json"
        val file = DocumentsContract.createDocument(resolver, folder, "application/json", name)
            ?: error("ファイルを作れませんでした")
        try {
            val stream = resolver.openOutputStream(file, "wt") ?: error("ファイルを開けませんでした")
            stream.use { it.write(json.toByteArray(Charsets.UTF_8)) }
        } catch (e: Exception) {
            // 途中までのファイルを、使えるバックアップと取り違えないよう片付ける（今作ったものだけ）
            runCatching { DocumentsContract.deleteDocument(resolver, file) }
            throw e
        }
    }
}
