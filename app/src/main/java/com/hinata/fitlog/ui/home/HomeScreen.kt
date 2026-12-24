package com.hinata.fitlog.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.domain.HomeSummary
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.mealSourceLabel
import com.hinata.fitlog.domain.weightGoalDifferenceLabel
import com.hinata.fitlog.ui.common.DateUtil
import com.hinata.fitlog.ui.strength.InsightViewModel
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import com.hinata.fitlog.ui.theme.EspressoScreenHeader

/**
 * ホーム画面。今日のおすすめ（ラズパイの判定）・当日サマリー（FR-06）・体重推移グラフ（FR-07）。
 *
 * @param onRecordExercise 今日のおすすめの筋トレ種目をタップしたとき（筋トレタブの記録画面を開く）
 */
@Composable
fun HomeScreen(
    onRecordExercise: (ExerciseAdvice) -> Unit = {},
    viewModel: HomeViewModel = viewModel(),
    insightViewModel: InsightViewModel = viewModel(),
) {
    val summary by viewModel.summary.collectAsState()
    val trend by viewModel.weightTrend.collectAsState()
    val period by viewModel.weightTrendPeriod.collectAsState()
    val goal by viewModel.weightGoal.collectAsState()
    val recommendation by viewModel.todayRecommendation.collectAsState()
    val menu by viewModel.todayMenu.collectAsState()
    val doneToday by viewModel.doneToday.collectAsState()
    val insight by insightViewModel.ui.collectAsState()

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            EspressoScreenHeader(
                title = "ホーム",
                subtitle = DateUtil.today(),
            )
        }

        // トレーニングの前に開いてすぐ分かるよう、いちばん上に出す
        item {
            TodayRecommendationSection(
                ui = recommendation,
                menu = menu,
                doneToday = doneToday,
                onMenuChoice = viewModel::onMenuChoice,
                onRefresh = viewModel::refreshRecommendation,
                onExerciseClick = onRecordExercise,
            )
        }

        // 今日に当てはまる傾向が見つかったときだけ出す（FR-17）
        if (insight.todayNotes.isNotEmpty()) {
            item { TodayInsightCard(insight.todayNotes) }
        }

        item {
            SummaryGrid(summary)
        }

        goal?.let {
            item { WeightGoalCard(current = summary.latestWeight?.weight, goal = it) }
        }

        item {
            WeightChart(
                trend = trend,
                goal = goal,
                period = period,
                onPeriodChange = viewModel::onWeightTrendPeriodChange,
            )
        }
    }
}

/** 本人の記録から見つかった傾向のうち、今日に当てはまるもの。くわしい結果は筋トレタブの「じぶん研究所」で見る */
@Composable
private fun TodayInsightCard(notes: List<String>) {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(
                "今日のあなたの場合",
                style = MaterialTheme.typography.titleMedium,
                color = EspressoColors.CreamText,
            )
            notes.forEach {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = EspressoColors.CreamText)
            }
            Text(
                "自分の記録から計算（くわしくは 筋トレ → じぶん研究所）",
                style = MaterialTheme.typography.labelSmall,
                color = EspressoColors.StoneMutedText,
            )
        }
    }
}

/** 目標体重までの差。目標は体重タブで設定する */
@Composable
private fun WeightGoalCard(current: Double?, goal: Double) {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                "目標体重",
                style = MaterialTheme.typography.labelMedium,
                color = EspressoColors.StoneMutedText,
            )
            Text(
                weightGoalDifferenceLabel(current, goal) ?: "目標 ${formatAmount(goal)} kg",
                style = MaterialTheme.typography.titleMedium,
                color = EspressoColors.CreamText,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 当日サマリーの2項目（FR-06）。1行に並べる */
@Composable
private fun SummaryGrid(summary: HomeSummary) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        SummaryCard(
            label = "最新体重",
            // 記録が1件もない場合は 0 ではなく未記録と分かる表示にする
            value = summary.latestWeight?.let { formatAmount(it.weight) } ?: "未記録",
            unit = if (summary.latestWeight != null) "kg" else null,
            // いつ時点の体重かが分からないと判断できないため日付を添える
            note = summary.latestWeight?.date ?: "体重タブから記録できます",
            modifier = Modifier.weight(1f),
        )
        SummaryCard(
            label = "摂取カロリー",
            value = summary.intakeKcal.toString(),
            unit = "kcal",
            // 0 kcal のときに「食べていないのか、取れていないのか」が分かるよう、どこから来た何件かを添える
            note = mealSourceLabel(summary.manualMealCount, summary.googleHealthMealCount),
            modifier = Modifier.weight(1f),
        )
    }
}

@Composable
private fun SummaryCard(
    label: String,
    value: String,
    unit: String?,
    note: String,
    modifier: Modifier = Modifier,
) {
    EspressoCard(modifier = modifier) {
        Column(modifier = Modifier.padding(14.dp)) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = EspressoColors.StoneMutedText,
            )
            Text(
                text = buildAnnotatedString {
                    withStyle(
                        SpanStyle(
                            fontSize = 25.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = EspressoColors.CreamText,
                        ),
                    ) {
                        append(value)
                    }
                    if (!unit.isNullOrBlank()) {
                        withStyle(
                            SpanStyle(
                                fontSize = 12.sp,
                                fontWeight = FontWeight.Medium,
                                color = EspressoColors.StoneMutedText,
                            ),
                        ) {
                            append(" $unit")
                        }
                    }
                },
                modifier = Modifier.padding(top = 4.dp),
            )
            Text(
                note,
                style = MaterialTheme.typography.bodySmall,
                color = EspressoColors.StoneMutedText,
                modifier = Modifier.padding(top = 2.dp),
            )
        }
    }
}
