package com.hinata.fitlog.ui.settings

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.data.ServerSettings
import com.hinata.fitlog.data.ServerSyncRules
import com.hinata.fitlog.data.ServerSyncStatus
import com.hinata.fitlog.ui.navigation.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 設定画面。下部ナビゲーションに表示するタブの切り替えと、
 * 自宅のラズパイ（FitLog サーバー）への送信の設定を担う。
 */
class SettingsViewModel(app: Application) : AndroidViewModel(app) {
    private val fitLogApp = app as FitLogApp
    private val store = fitLogApp.tabVisibilityStore
    private val serverStore = fitLogApp.serverSyncStore
    private val serverSync = fitLogApp.serverSync

    /** 表示中のタブ。ホーム・設定は対象外（常に表示されるため候補に出さない） */
    val visibleTabs: StateFlow<Set<Destination>> = store.visibleTabs

    /** タブの表示/非表示を切り替える */
    fun setTabVisible(destination: Destination, visible: Boolean) {
        store.setVisible(destination, visible)
    }

    /** ラズパイの送り先と合言葉 */
    val serverSettings: StateFlow<ServerSettings> = serverStore.settings

    /** 最後に送れた日時と、最後に試したときの結果 */
    val serverStatus: StateFlow<ServerSyncStatus> = serverStore.status

    /** 「今すぐ送る」の途中かどうか。二重に押されないようにするためにも使う */
    private val _sending = MutableStateFlow(false)
    val sending: StateFlow<Boolean> = _sending.asStateFlow()

    /** 送り先と合言葉を保存する。送り先は "http://IP:ポート" の形にそろえてから保存する */
    fun saveServerSettings(baseUrl: String, token: String) {
        serverStore.saveSettings(ServerSyncRules.normalizeBase(baseUrl).orEmpty(), token.trim())
    }

    /** Wi-Fi かどうか・前回から変わったかに関係なく、今すぐ送る。結果は serverStatus に出る */
    fun sendNow() {
        if (_sending.value) return
        _sending.value = true
        viewModelScope.launch {
            try {
                serverSync.sync(manual = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                serverStore.recordFailure("送れませんでした: ${e.message}")
            } finally {
                _sending.value = false
            }
        }
    }
}
