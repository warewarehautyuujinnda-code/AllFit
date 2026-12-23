package com.hinata.fitlog.ui.running

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.domain.RunningInsights
import com.hinata.fitlog.domain.runHistoryOf
import com.hinata.fitlog.domain.runningInsightsOf
import com.hinata.fitlog.ui.common.currentDateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class RunningInsightUi(
    /** 計算が終わるまで true */
    val loading: Boolean = true,
    val insights: RunningInsights? = null,
)

/**
 * ラン研究所（FR-19）。端末にある記録と Google Health の写しから、開くたびに計算する。
 * 結果は記録ではないので、保存も書き出しもしない。
 */
class RunningInsightViewModel(app: Application) : AndroidViewModel(app) {
    private val fitLogApp = app as FitLogApp

    val ui: StateFlow<RunningInsightUi> = combine(
        fitLogApp.database.strengthDao().observeAll(),
        fitLogApp.database.runningDao().observeAll(),
        fitLogApp.googleHealthData,
        currentDateFlow(),
    ) { strength, localRuns, googleHealth, today ->
        val history = runHistoryOf(localRuns, googleHealth?.exercise.orEmpty())
        RunningInsightUi(loading = false, insights = runningInsightsOf(history, strength, today))
    }
        // 並べ替え検定で数千回の計算をするので、画面を動かすスレッドでは行わない
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), RunningInsightUi())
}
