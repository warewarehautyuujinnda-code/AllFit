package com.hinata.fitlog.ui.strength

import androidx.activity.compose.BackHandler
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hinata.fitlog.domain.BodyPart
import com.hinata.fitlog.domain.ExerciseRef
import com.hinata.fitlog.ui.common.DateUtil
import java.time.LocalDate
import kotlinx.coroutines.launch

/**
 * 筋トレタブ（FR-02）の入り口。
 * カレンダー → 種目選択 → セット入力 の3画面と、カレンダーから開く種目別推移を
 * タブ内の状態で切り替える。
 * 下部ナビゲーションの構成は変えたくないため、ここでは入れ子の NavHost を作らず内部状態で持つ。
 */
private sealed interface StrengthRoute {
    data object Calendar : StrengthRoute
    data object Picker : StrengthRoute
    data class Input(val ref: ExerciseRef) : StrengthRoute

    /** 種目別推移。[ex] が null なら「種目別推移」ボタンから来たことを表し、よくやる種目を出す */
    data class Trend(val ex: String?) : StrengthRoute
}

/**
 * タブ切替（Navigation の saveState/restoreState）・画面回転・プロセス再生成をまたいで
 * 開いていた画面（特にセット入力画面）を維持するための Saver。
 */
private val StrengthRouteSaver = listSaver<StrengthRoute, String?>(
    save = { route ->
        when (route) {
            StrengthRoute.Calendar -> listOf("calendar")
            StrengthRoute.Picker -> listOf("picker")
            is StrengthRoute.Input -> listOf("input", route.ref.ex, route.ref.part?.id)
            is StrengthRoute.Trend -> listOf("trend", route.ex)
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "picker" -> StrengthRoute.Picker
            "input" -> saved.getOrNull(1)?.let { ex ->
                StrengthRoute.Input(ExerciseRef(ex, BodyPart.fromId(saved.getOrNull(2))))
            } ?: StrengthRoute.Calendar
            "trend" -> StrengthRoute.Trend(saved.getOrNull(1))
            else -> StrengthRoute.Calendar
        }
    },
)

@Composable
fun StrengthScreen(viewModel: StrengthViewModel = viewModel()) {
    val items by viewModel.items.collectAsState()
    val exercises by viewModel.exercises.collectAsState()
    val pendingExercises by viewModel.pendingExercises.collectAsState()
    val weekTargets by viewModel.weekTargets.collectAsState()

    var route by rememberSaveable(stateSaver = StrengthRouteSaver) {
        mutableStateOf<StrengthRoute>(StrengthRoute.Calendar)
    }
    var selectedDate by rememberSaveable { mutableStateOf(DateUtil.today()) }

    // 画面を切り替えても同じ状態を使い回すので、保存直後のメッセージが遷移先で出せる
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 種目の追加・編集・削除の結果は、画面をまたいで同じスナックバーに出す
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    val today = LocalDate.now()
    val selected = remember(selectedDate) {
        runCatching { LocalDate.parse(selectedDate) }.getOrDefault(today)
    }

    BackHandler(enabled = route != StrengthRoute.Calendar) {
        route = if (route is StrengthRoute.Input) StrengthRoute.Picker else StrengthRoute.Calendar
    }

    when (val current = route) {
        StrengthRoute.Calendar -> StrengthCalendarScreen(
            records = items,
            today = today,
            selectedDate = selected,
            snackbarHostState = snackbarHostState,
            onSelectDate = { selectedDate = it.toString() },
            onAdd = { route = StrengthRoute.Picker },
            onShowTrend = { ex -> route = StrengthRoute.Trend(ex) },
            onDeleteRecords = { ids -> viewModel.deleteRecords(ids) },
        )

        StrengthRoute.Picker -> ExercisePickerScreen(
            records = items,
            exercises = exercises,
            today = today,
            plannedExercises = pendingExercises,
            snackbarHostState = snackbarHostState,
            onBack = { route = StrengthRoute.Calendar },
            onPick = { ref -> route = StrengthRoute.Input(ref) },
            onAddExercise = { name, part -> viewModel.addExercise(name, part) },
            onEditExercise = { currentName, newName, description, part ->
                viewModel.updateExercise(currentName, newName, description, part)
            },
            onHideExercise = { name, part -> viewModel.hideExercise(name, part) },
        )

        is StrengthRoute.Trend -> ExerciseTrendScreen(
            records = items,
            today = today,
            initialExercise = current.ex,
            onBack = { route = StrengthRoute.Calendar },
        )

        is StrengthRoute.Input -> SetInputScreen(
            ref = current.ref,
            date = selectedDate,
            description = exercises.firstOrNull { it.name.trim() == current.ref.ex.trim() }?.description,
            lastRecord = items.firstOrNull { it.record.ex == current.ref.ex },
            // 直近の記録にメモが無いこともあるので、メモのある一番新しい記録を探して出す
            lastMemoRecord = items.firstOrNull {
                it.record.ex == current.ref.ex && !it.record.memo.isNullOrBlank()
            },
            weekTarget = weekTargets.firstOrNull { it.exerciseName.trim() == current.ref.ex.trim() },
            snackbarHostState = snackbarHostState,
            onDateChange = { selectedDate = it },
            onBack = { route = StrengthRoute.Picker },
            onSave = { sets, memo ->
                val ok = viewModel.save(
                    date = selectedDate,
                    exText = current.ref.ex,
                    part = current.ref.part,
                    sets = sets,
                    memo = memo,
                )
                if (ok) route = StrengthRoute.Calendar
                scope.launch {
                    snackbarHostState.showSnackbar(
                        if (ok) "保存しました"
                        else "重量・回数は正の数、RPE は 1〜10 で入力してください"
                    )
                }
            },
        )
    }
}
