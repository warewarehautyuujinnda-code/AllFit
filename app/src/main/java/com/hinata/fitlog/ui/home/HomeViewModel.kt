package com.hinata.fitlog.ui.home

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.data.JudgmentRules
import com.hinata.fitlog.data.TodayRecommendationUi
import com.hinata.fitlog.domain.HomeSummary
import com.hinata.fitlog.domain.MenuChoice
import com.hinata.fitlog.domain.TodayMenu
import com.hinata.fitlog.domain.todayMenuOf
import com.hinata.fitlog.domain.TrendPeriod
import com.hinata.fitlog.domain.WeightTrend
import com.hinata.fitlog.domain.WeeklyGoalSummary
import com.hinata.fitlog.domain.homeSummaryOf
import com.hinata.fitlog.domain.runHistoryOf
import com.hinata.fitlog.domain.weightTrendOf
import com.hinata.fitlog.domain.runningDistanceOf
import com.hinata.fitlog.domain.strengthProgressOf
import com.hinata.fitlog.domain.weekStartOf
import com.hinata.fitlog.domain.weeklyPlanFor
import com.hinata.fitlog.ui.common.DateUtil
import com.hinata.fitlog.ui.common.currentDateFlow
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn

/**
 * ホーム画面（FR-06〜07）。当日サマリーと体重推移グラフの購読を担う。
 */
class HomeViewModel(app: Application) : AndroidViewModel(app) {
    private val db = (app as FitLogApp).database

    private val weights = db.weightDao().observeAll()
    private val meals = db.mealDao().observeAll()

    /** ラズパイから取った Google Health の食事・運動の写し（まだ無ければ null） */
    private val googleHealth = (app as FitLogApp).googleHealthData

    /**
     * 当日サマリー（FR-06）。摂取カロリーは、FitLog で手入力した食事と Google Health の食事を合わせたもの。
     * 「今日」は購読時ではなく集計のたびに評価するので、日付をまたいでも次の更新で正しくなる。
     */
    val summary: StateFlow<HomeSummary> =
        combine(weights, meals, googleHealth) { w, m, gh ->
            homeSummaryOf(w, m, DateUtil.today(), gh?.nutrition.orEmpty())
        }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), HomeSummary())

    /** 体重推移グラフ（FR-07）の表示期間。既定は3ヶ月 */
    private val _weightTrendPeriod = MutableStateFlow(TrendPeriod.THREE_MONTHS)
    val weightTrendPeriod: StateFlow<TrendPeriod> = _weightTrendPeriod.asStateFlow()

    /** 体重推移グラフ（FR-07） */
    val weightTrend: StateFlow<WeightTrend> = combine(weights, _weightTrendPeriod) { w, p ->
        weightTrendOf(w, p)
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeightTrend())

    /** 体重推移グラフの表示期間を切り替える */
    fun onWeightTrendPeriodChange(period: TrendPeriod) {
        _weightTrendPeriod.value = period
    }

    /** 目標体重(kg)。設定の入り口は体重タブにあり、ここでは表示にだけ使う */
    val weightGoal: StateFlow<Double?> = (app as FitLogApp).weightGoalStore.goal

    private val planRepository = (app as FitLogApp).planRepository
    private val strengthRecords = db.strengthDao().observeAll()
    /** FitLog のランと、Google Health にだけあるラン（同じランは1回として数える） */
    private val runningRecords = combine(db.runningDao().observeAll(), googleHealth) { local, gh ->
        runHistoryOf(local, gh?.exercise.orEmpty()).records
    }
    private val currentDate = currentDateFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    private val planContextWithoutDate = combine(
        planRepository.observeGoals(),
        planRepository.observeWeeklyPlans(),
        planRepository.observeStrengthTargets(),
    ) { goals, plans, targets -> Triple(goals, plans, targets) }

    private val planContext = combine(planContextWithoutDate, currentDate) { context, date -> context to date }

    val weeklyGoalSummary: StateFlow<WeeklyGoalSummary> = combine(
        planContext, strengthRecords, runningRecords, weights, weightGoal,
    ) { (context, date), strengthRecs, runningRecs, weightRecs, wGoal ->
        val (goals, plans, targets) = context
        val weekStart = weekStartOf(date)
        val plan = weeklyPlanFor(plans, weekStart)
        val latestGoal = goals.maxByOrNull { it.createdAt }
        WeeklyGoalSummary(
            goalTitle = latestGoal?.title,
            goalTargetDate = latestGoal?.targetDate,
            strength = plan?.let { strengthProgressOf(targets, strengthRecs, weekStart) },
            runningActualKm = plan?.targetRunningKm?.let { runningDistanceOf(runningRecs, weekStart) },
            runningTargetKm = plan?.targetRunningKm,
            weightCurrent = weightRecs.firstOrNull()?.weight,
            weightGoal = wGoal,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), WeeklyGoalSummary())

    private val serverSyncStore = (app as FitLogApp).serverSyncStore

    /**
     * ラズパイの「今日のおすすめ」。取ってくるのはアプリを開いたときと「更新」を押したとき（FitLogApp.refreshFromServer）。
     * 家の外では、最後に取れた判定を出す（今日の判定でなければ、カードでそう分かるようにする）。
     */
    val todayRecommendation: StateFlow<TodayRecommendationUi> = combine(
        serverSyncStore.settings,
        serverSyncStore.judgment,
        serverSyncStore.judgmentMessage,
        (app as FitLogApp).serverRefreshing,
        currentDate,
    ) { settings, cached, message, isRefreshing, date ->
        JudgmentRules.uiStateOf(
            configured = settings.isConfigured,
            cached = cached,
            today = date,
            refreshing = isRefreshing,
            message = message,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), TodayRecommendationUi())

    private val menuChoiceStore = (app as FitLogApp).menuChoiceStore

    /** 今日の筋トレのメニュー。ラズパイの判定に、本人が選んだ部位・時間・調子を当てはめたもの。選べないときは null */
    val todayMenu: StateFlow<TodayMenu?> = combine(
        todayRecommendation, menuChoiceStore.choice, currentDate,
    ) { ui, saved, date ->
        ui.judgment?.let { todayMenuOf(it, saved.on(date), date) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    fun onMenuChoice(choice: MenuChoice) = menuChoiceStore.save(choice, LocalDate.now())

    /** 「更新」ボタン。記録を送ってから（変わっていれば）、Google Health の写しと今日のおすすめを取り直す */
    fun refreshRecommendation() {
        getApplication<FitLogApp>().refreshFromServer(manual = true)
    }
}
