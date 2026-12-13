package com.hinata.fitlog

import android.app.Application
import com.hinata.fitlog.data.AppDatabase
import com.hinata.fitlog.data.FitLogRepository
import com.hinata.fitlog.data.PlanRepository
import com.hinata.fitlog.data.RunningRepository
import com.hinata.fitlog.data.ServerSync
import com.hinata.fitlog.data.ServerSyncStore
import com.hinata.fitlog.data.StrengthRepository
import com.hinata.fitlog.data.TabVisibilityStore
import com.hinata.fitlog.data.WeightGoalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * アプリ全体で共有する DB インスタンスを保持する Application クラス。
 */
class FitLogApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    /** 4種別をまたぐ操作（書き出し・読み込み・全削除・件数）の入り口 */
    val repository: FitLogRepository by lazy { FitLogRepository(database) }

    /** ランニングの記録とGPS内訳をまとめて扱う入り口 */
    val runningRepository: RunningRepository by lazy { RunningRepository(database) }

    /** 筋トレの記録とセットごとの内訳をまとめて扱う入り口 */
    val strengthRepository: StrengthRepository by lazy { StrengthRepository(database) }

    /** 目標体重の保存先。体重タブとホームの両方から同じ値を読む */
    val weightGoalStore: WeightGoalStore by lazy { WeightGoalStore(this) }

    /** 表示するタブの保存先。設定タブと下部ナビゲーションの両方から同じ値を読む */
    val tabVisibilityStore: TabVisibilityStore by lazy { TabVisibilityStore(this) }

    val planRepository: PlanRepository by lazy { PlanRepository(database) }

    /** 自宅サーバー（ラズパイ）の送り先・合言葉と、送った結果の保存先 */
    val serverSyncStore: ServerSyncStore by lazy { ServerSyncStore(this) }

    /** 体重・筋トレの記録の写しをラズパイへ送る係 */
    val serverSync: ServerSync by lazy { ServerSync(this, repository, serverSyncStore) }

    /**
     * 画面を開いたとき・閉じたときに呼ぶ。Wi-Fi につながっていて、前回から記録が
     * 変わっているときだけ、裏でラズパイへ送る。失敗してもアプリには何も起きない。
     */
    fun syncToServerInBackground() {
        applicationScope.launch {
            try {
                serverSync.sync(manual = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 自動送信の失敗でアプリを落とさない。結果は次に送れたときに分かる
            }
        }
    }

    /**
     * アプリを開いたときに呼ぶ。記録の写しを送ってから（変わっていれば）、ラズパイの「今日のおすすめ」を
     * 取ってくる。送ってから取ることで、今日の記録まで入った判定になる。どちらも Wi-Fi のときだけ。
     */
    fun syncAndFetchJudgmentInBackground() {
        applicationScope.launch {
            try {
                serverSync.sync(manual = false)
                serverSync.fetchJudgment(manual = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 自動の更新の失敗でアプリを落とさない。ホームには前に取れた判定が出たまま
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { planRepository.syncSeeds() }
    }
}
