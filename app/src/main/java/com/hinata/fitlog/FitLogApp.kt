package com.hinata.fitlog

import android.app.Application
import com.hinata.fitlog.data.AppDatabase
import com.hinata.fitlog.data.AutoBackup
import com.hinata.fitlog.data.AutoBackupStore
import com.hinata.fitlog.data.FitLogRepository
import com.hinata.fitlog.data.GoogleHealthData
import com.hinata.fitlog.data.GoogleHealthRules
import com.hinata.fitlog.data.GoogleHealthStore
import com.hinata.fitlog.data.InputDraftStore
import com.hinata.fitlog.data.PlanRepository
import com.hinata.fitlog.data.RestTimer
import com.hinata.fitlog.data.RunningRepository
import com.hinata.fitlog.data.ServerSync
import com.hinata.fitlog.data.ServerSyncRules
import com.hinata.fitlog.data.ServerSyncStore
import com.hinata.fitlog.data.StrengthRepository
import com.hinata.fitlog.data.TabVisibilityStore
import com.hinata.fitlog.data.MenuChoiceStore
import com.hinata.fitlog.data.WeightGoalStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * アプリ全体で共有する DB インスタンスを保持する Application クラス。
 */
class FitLogApp : Application() {
    private val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }

    /** 4種別をまたぐ操作（書き出し・読み込み・件数）の入り口 */
    val repository: FitLogRepository by lazy { FitLogRepository(database, weightGoalStore) }

    /** 自動バックアップの保存先フォルダと、最後の結果 */
    val autoBackupStore: AutoBackupStore by lazy { AutoBackupStore(this) }

    private val autoBackup: AutoBackup by lazy { AutoBackup(this, repository, autoBackupStore) }

    /** アプリを開いたときと、保存先を選んだときに呼ぶ。前回から7日たっていなければ何もしない */
    fun backUpIfDue() {
        applicationScope.launch { autoBackup.runIfDue() }
    }

    /** ランニングの記録とGPS内訳をまとめて扱う入り口 */
    val runningRepository: RunningRepository by lazy { RunningRepository(database) }

    /** 筋トレの記録とセットごとの内訳をまとめて扱う入り口 */
    val strengthRepository: StrengthRepository by lazy { StrengthRepository(database) }

    /** 筋トレの入力途中の内容 */
    val inputDraftStore: InputDraftStore by lazy { InputDraftStore(this) }

    /** 筋トレの休憩タイマー。画面を移っても計り続けるよう、アプリ全体で1つだけ持つ */
    val restTimer: RestTimer by lazy { RestTimer(this) }

    /** 目標体重の保存先。体重タブとホームの両方から同じ値を読む */
    val weightGoalStore: WeightGoalStore by lazy { WeightGoalStore(this) }

    /** 表示するタブの保存先。設定タブと下部ナビゲーションの両方から同じ値を読む */
    val tabVisibilityStore: TabVisibilityStore by lazy { TabVisibilityStore(this) }

    /** ホームで選んだ、今日の部位・時間・調子の保存先 */
    val menuChoiceStore: MenuChoiceStore by lazy { MenuChoiceStore(this) }

    val planRepository: PlanRepository by lazy { PlanRepository(database) }

    /** 自宅サーバー（ラズパイ）の送り先・合言葉と、送った結果の保存先 */
    val serverSyncStore: ServerSyncStore by lazy { ServerSyncStore(this) }

    /** ラズパイから取った Google Health の食事・運動の写しの保存先 */
    val googleHealthStore: GoogleHealthStore by lazy { GoogleHealthStore(this, applicationScope) }

    /** 体重・筋トレの記録の写しをラズパイへ送り、今日のおすすめ・Google Health の写しを取ってくる係 */
    val serverSync: ServerSync by lazy { ServerSync(this, repository, serverSyncStore, googleHealthStore) }

    /**
     * 画面に出してよい Google Health の食事・運動の写し。まだ取れていない・送り先が変わったときは null。
     * ホーム・食事タブ・ランニングタブが同じものを読む。
     */
    val googleHealthData: StateFlow<GoogleHealthData?> by lazy {
        combine(googleHealthStore.cache, serverSyncStore.settings) { cache, settings ->
            GoogleHealthRules.visibleData(cache, settings)
        }.stateIn(applicationScope, SharingStarted.Eagerly, null)
    }

    private val _serverRefreshing = MutableStateFlow(false)

    /** ラズパイとやりとりしている途中なら true。ホーム・食事・ランの「更新」の表示に使う */
    val serverRefreshing: StateFlow<Boolean> = _serverRefreshing.asStateFlow()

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
     * ラズパイとのやりとりをまとめて行う。アプリを開いたときと、ホーム・食事・ランの「更新」で呼ぶ。
     *
     * 1. 記録の写しを送る（変わっていれば）
     * 2. Google Health の食事・運動の写しを取る（ラズパイがその場で Google Health から取り直してから返す）
     * 3. 今日のおすすめを取る（1 で送れなかったときは取らず、前に取れたものを出したままにする）
     *
     * この順にすることで、おすすめが今日の記録・今日の食事まで入った判定になる。
     * 自動（[manual] = false）は Wi-Fi のときだけ取りに行く。すでに動いている途中なら何もしない。
     */
    fun refreshFromServer(manual: Boolean) {
        if (!_serverRefreshing.compareAndSet(false, true)) return
        applicationScope.launch {
            try {
                val sent = serverSync.sync(manual = false, requireWifi = !manual)
                serverSync.fetchGoogleHealth(manual = manual)
                if (ServerSyncRules.canFetchJudgment(sent.outcome)) {
                    serverSync.fetchJudgment(manual = manual)
                } else {
                    ServerSyncRules.judgmentSkippedMessage(sent)?.let(serverSyncStore::recordJudgmentFailure)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // 失敗でアプリを落とさない。画面には前に取れた内容が出たまま
                if (manual) {
                    serverSyncStore.recordJudgmentFailure("更新できませんでした（${e.message ?: e::class.simpleName}）")
                }
            } finally {
                _serverRefreshing.value = false
            }
        }
    }

    override fun onCreate() {
        super.onCreate()
        applicationScope.launch { planRepository.syncSeeds() }
    }
}
