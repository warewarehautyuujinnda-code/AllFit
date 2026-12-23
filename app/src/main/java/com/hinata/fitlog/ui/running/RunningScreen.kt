package com.hinata.fitlog.ui.running

import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Science
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.formatElapsed
import com.hinata.fitlog.domain.formatPace
import com.hinata.fitlog.running.RunStatus
import com.hinata.fitlog.running.RunTrackState
import com.hinata.fitlog.running.RunTrackingController
import com.hinata.fitlog.running.hasTrackingPermissions
import com.hinata.fitlog.running.trackingPermissions
import com.hinata.fitlog.ui.common.GoogleHealthStatusLine
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import com.hinata.fitlog.ui.theme.EspressoScreenHeader
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * ランニングタブの入り口。
 * メイン（グラフ+タイマー+直近3件）→ 手入力 / ラン研究所 / 一覧 → 詳細 の画面をタブ内の状態で切り替える。
 * 筋トレタブと同様、下部ナビゲーションの構成は変えたくないため、入れ子の NavHost は作らない。
 */
private sealed interface RunningRoute {
    data object Main : RunningRoute
    data object ManualEntry : RunningRoute
    data object List : RunningRoute
    data class Detail(val runId: String) : RunningRoute
    data object Insight : RunningRoute
}

/** タブ切替・画面回転・プロセス再生成をまたいで開いていた画面を維持するための Saver */
private val RunningRouteSaver = listSaver<RunningRoute, String>(
    save = { route ->
        when (route) {
            RunningRoute.Main -> listOf("main")
            RunningRoute.ManualEntry -> listOf("manual")
            RunningRoute.List -> listOf("list")
            is RunningRoute.Detail -> listOf("detail", route.runId)
            RunningRoute.Insight -> listOf("insight")
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "manual" -> RunningRoute.ManualEntry
            "list" -> RunningRoute.List
            "insight" -> RunningRoute.Insight
            "detail" -> saved.getOrNull(1)?.let { RunningRoute.Detail(it) } ?: RunningRoute.Main
            else -> RunningRoute.Main
        }
    },
)

@Composable
fun RunningScreen(viewModel: RunningViewModel = viewModel()) {
    var route by rememberSaveable(stateSaver = RunningRouteSaver) {
        mutableStateOf<RunningRoute>(RunningRoute.Main)
    }
    val items by viewModel.items.collectAsState()
    val history by viewModel.history.collectAsState()

    BackHandler(enabled = route != RunningRoute.Main) {
        route = if (route is RunningRoute.Detail) RunningRoute.List else RunningRoute.Main
    }

    when (val current = route) {
        RunningRoute.Main -> RunningMainScreen(
            viewModel = viewModel,
            onOpenList = { route = RunningRoute.List },
            onOpenManualEntry = { route = RunningRoute.ManualEntry },
            onOpenDetail = { item -> route = RunningRoute.Detail(item.id) },
            onOpenInsight = { route = RunningRoute.Insight },
        )

        RunningRoute.Insight -> RunningInsightScreen(onBack = { route = RunningRoute.Main })

        RunningRoute.ManualEntry -> RunningManualEntryScreen(
            onBack = { route = RunningRoute.Main },
            onSave = viewModel::save,
        )

        RunningRoute.List -> RunningListScreen(
            history = history,
            onBack = { route = RunningRoute.Main },
            onOpenDetail = { item -> route = RunningRoute.Detail(item.id) },
            onDelete = { viewModel.delete(it) },
        )

        is RunningRoute.Detail -> {
            // 常に最新の記録を表示するため id で引き直す（DB 読み込み待ちの瞬間は描画しない）
            val item = items.firstOrNull { it.id == current.runId }
            val googleHealthRun = item?.let { history.fromGoogleHealth[it.id] }
            if (item != null && googleHealthRun != null) {
                // Google Health にだけあるラン。FitLog では消せない・メモも書けない
                GoogleHealthRunDetailScreen(
                    run = googleHealthRun,
                    record = item,
                    onBack = { route = RunningRoute.List },
                )
            } else if (item != null) {
                val splits by remember(item.id) { viewModel.splitsFor(item.id) }
                    .collectAsState(initial = emptyList())
                val points by remember(item.id) { viewModel.pointsFor(item.id) }
                    .collectAsState(initial = emptyList())
                RunningDetailScreen(
                    item = item,
                    splits = splits,
                    points = points,
                    onBack = { route = RunningRoute.List },
                    onDelete = {
                        viewModel.delete(item)
                        route = RunningRoute.List
                    },
                    onSaveMemo = { memo -> viewModel.saveMemo(item, memo) },
                    linkedGoogleHealth = history.linked[item.id],
                )
            }
        }
    }
}

@Composable
private fun RunningMainScreen(
    viewModel: RunningViewModel,
    onOpenList: () -> Unit,
    onOpenManualEntry: () -> Unit,
    onOpenDetail: (RunningEntity) -> Unit,
    onOpenInsight: () -> Unit,
) {
    val context = LocalContext.current
    val items by viewModel.items.collectAsState()
    val trend by viewModel.trend.collectAsState()
    val trendPeriod by viewModel.trendPeriod.collectAsState()
    val trendMetric by viewModel.trendMetric.collectAsState()
    val monthlyTotalKm by viewModel.monthlyTotalKm.collectAsState()
    val trackState by viewModel.trackState.collectAsState()
    val weeklyProgress by viewModel.weeklyRunningProgress.collectAsState()
    val history by viewModel.history.collectAsState()
    val googleHealthStatus by viewModel.googleHealthStatus.collectAsState()

    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) { granted ->
        if (granted.values.all { it }) {
            RunTrackingController.start(context)
        } else {
            scope.launch { snackbarHostState.showSnackbar("位置情報の使用を許可すると計測できます") }
        }
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            EspressoScreenHeader(
                title = "ランニング",
                actions = {
                    TextButton(onClick = onOpenList) { Text("記録") }
                },
            )

            RunningWeekCalendar(
                records = items,
                today = LocalDate.now(),
                modifier = Modifier.padding(top = 12.dp),
            )

            RunningChart(
                trend = trend,
                latest = items.firstOrNull(),
                monthlyTotalKm = monthlyTotalKm,
                period = trendPeriod,
                metric = trendMetric,
                onPeriodChange = viewModel::selectTrendPeriod,
                onMetricChange = viewModel::selectTrendMetric,
                modifier = Modifier.padding(top = 12.dp),
            )

            OutlinedButton(
                onClick = onOpenInsight,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, EspressoColors.Border),
                colors = ButtonDefaults.outlinedButtonColors(
                    containerColor = EspressoColors.Surface,
                    contentColor = EspressoColors.CreamText,
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Icon(Icons.Filled.Science, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("ラン研究所", modifier = Modifier.padding(start = 4.dp))
            }

            if (weeklyProgress != null) {
                Text(
                    "残り目標: ${formatAmount(weeklyProgress!!.remainingKm)} km" +
                        "（目標 ${formatAmount(weeklyProgress!!.targetKm)} km）",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 12.dp),
                )
            }

            TimerCard(
                state = trackState,
                onStart = {
                    if (hasTrackingPermissions(context)) {
                        RunTrackingController.start(context)
                    } else {
                        permissionLauncher.launch(trackingPermissions())
                    }
                },
                onStop = { RunTrackingController.stop(context) },
                modifier = Modifier.padding(top = 16.dp),
            )

            TextButton(
                onClick = onOpenManualEntry,
                modifier = Modifier.padding(top = 4.dp),
            ) { Text("手入力で記録を追加") }

            Text(
                "直近の記録",
                style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.padding(top = 12.dp),
            )
            if (items.isEmpty()) {
                Text(
                    "まだ記録がありません",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 8.dp),
                )
            } else {
                Column(
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 8.dp),
                ) {
                    items.take(RECENT_COUNT).forEach { item ->
                        RunningRow(
                            item = item,
                            onDelete = if (history.isFromGoogleHealth(item)) null else ({ viewModel.delete(item) }),
                            onClick = { onOpenDetail(item) },
                            sourceNote = runSourceNote(history, item),
                        )
                    }
                }
            }

            // Fitbit Air のラン（Google Health）がいつ時点のものか。家の外では最後に取れた時点のまま
            GoogleHealthStatusLine(
                status = googleHealthStatus,
                onRefresh = viewModel::refreshGoogleHealth,
                modifier = Modifier.padding(top = 8.dp),
            )
        }
    }
}

/** タイマー(この画面の主役)。開始/停止と、計測中の経過時間・距離・平均ペースを表示する */
@Composable
private fun TimerCard(
    state: RunTrackState,
    onStart: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val pace = formatPace(state.distanceKm, state.elapsedSec / 60.0)
    val tracking = state.status == RunStatus.TRACKING

    EspressoCard(modifier = modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(formatElapsed(state.elapsedSec), style = MaterialTheme.typography.displayMedium)

            Spacer(Modifier.height(12.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(32.dp)) {
                TimerStat(label = "距離", value = "${formatAmount(state.distanceKm)} km")
                TimerStat(label = "ペース", value = pace?.let { "$it /km" } ?: "—")
            }

            Spacer(Modifier.height(20.dp))

            if (tracking) {
                Button(
                    onClick = onStop,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.error,
                    ),
                ) { Text("停止") }
            } else {
                Button(onClick = onStart) { Text("開始") }
            }
        }
    }
}

@Composable
private fun TimerStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}

private const val RECENT_COUNT = 3
