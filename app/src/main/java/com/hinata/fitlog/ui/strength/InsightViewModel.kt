package com.hinata.fitlog.ui.strength

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.domain.InsightFinding
import com.hinata.fitlog.domain.loggedCarbsByDate
import com.hinata.fitlog.domain.nextExperimentOf
import com.hinata.fitlog.domain.personalInsightsOf
import com.hinata.fitlog.domain.runHistoryOf
import com.hinata.fitlog.domain.todayInsightNotes
import com.hinata.fitlog.ui.common.currentDateFlow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn

data class InsightUi(
    /** 計算が終わるまで true */
    val loading: Boolean = true,
    val findings: List<InsightFinding> = emptyList(),
    val nextExperiment: InsightFinding? = null,
    /** 今日に当てはまる傾向。無ければ空 */
    val todayNotes: List<String> = emptyList(),
)

/**
 * じぶん研究所（FR-17）。端末にある記録と Google Health の写しから、開くたびに計算する。
 * 結果は記録ではないので、保存も書き出しもしない。ホームと研究所の画面が使う。
 */
class InsightViewModel(app: Application) : AndroidViewModel(app) {
    private val db = (app as FitLogApp).database

    val ui: StateFlow<InsightUi> = combine(
        db.strengthDao().observeAll(),
        db.runningDao().observeAll(),
        db.mealDao().observeAll(),
        (app as FitLogApp).googleHealthData,
        currentDateFlow(),
    ) { records, localRuns, meals, googleHealth, today ->
        val runs = runHistoryOf(localRuns, googleHealth?.exercise.orEmpty()).records
        val carbs = loggedCarbsByDate(meals, googleHealth?.nutrition.orEmpty())
        val findings = personalInsightsOf(records, runs, carbs)
        InsightUi(
            loading = false,
            findings = findings,
            nextExperiment = nextExperimentOf(findings),
            todayNotes = todayInsightNotes(findings, records, runs, carbs, today),
        )
    }
        // 並べ替え検定で数千回の計算をするので、画面を動かすスレッドでは行わない
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), InsightUi())
}
