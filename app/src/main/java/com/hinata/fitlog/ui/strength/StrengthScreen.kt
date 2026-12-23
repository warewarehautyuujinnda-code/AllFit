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
import com.hinata.fitlog.domain.inputTextOf
import com.hinata.fitlog.domain.partOfExercise
import com.hinata.fitlog.domain.partOfExerciseName
import com.hinata.fitlog.ui.common.DateUtil
import com.hinata.fitlog.ui.common.rememberRecordDate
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

    /**
     * セット入力。ホームの「今日のおすすめ」から来たときは [recommendation]（目安として出す一言）・
     * [prefill]（入れておくセット）・[requestId]（頼みごとの番号）が入る。種目選択から来たときは空のまま。
     * [openedFromHome] はどこから開いたか。ホームのおすすめから開いたときは true で、「戻る」でホームへ戻す（Issue #126）。
     */
    data class Input(
        val ref: ExerciseRef,
        val recommendation: String? = null,
        val prefill: List<SetDraft> = emptyList(),
        val requestId: Long = 0L,
        val openedFromHome: Boolean = false,
    ) : StrengthRoute

    /** 保存済みの記録の編集 */
    data class Edit(val recordId: String) : StrengthRoute

    /** 種目別推移。[ex] が null なら「種目別推移」ボタンから来たことを表し、よくやる種目を出す */
    data class Trend(val ex: String?) : StrengthRoute

    /** じぶん研究所（FR-17） */
    data object Insight : StrengthRoute
}

private const val INVALID_SETS_MESSAGE = "重量・回数は正の数、RPE は 1〜10 で入力してください"

/**
 * タブ切替（Navigation の saveState/restoreState）・画面回転・プロセス再生成をまたいで
 * 開いていた画面（特にセット入力画面）を維持するための Saver。
 *
 * おすすめから入れておいたセット（[StrengthRoute.Input.prefill]）は保存しない。
 * 入力中の値はセット入力画面が自分で保存して戻すので、入れておいた値を後から入れ直す必要がないため。
 */
private val StrengthRouteSaver = listSaver<StrengthRoute, String?>(
    save = { route ->
        when (route) {
            StrengthRoute.Calendar -> listOf("calendar")
            StrengthRoute.Picker -> listOf("picker")
            is StrengthRoute.Input -> listOf(
                "input",
                route.ref.ex,
                route.ref.part?.id,
                route.requestId.toString(),
                route.recommendation,
                if (route.openedFromHome) "home" else "picker",
            )
            is StrengthRoute.Edit -> listOf("edit", route.recordId)
            is StrengthRoute.Trend -> listOf("trend", route.ex)
            StrengthRoute.Insight -> listOf("insight")
        }
    },
    restore = { saved ->
        when (saved.firstOrNull()) {
            "picker" -> StrengthRoute.Picker
            "input" -> saved.getOrNull(1)?.let { ex ->
                StrengthRoute.Input(
                    ref = ExerciseRef(ex, BodyPart.fromId(saved.getOrNull(2))),
                    requestId = saved.getOrNull(3)?.toLongOrNull() ?: 0L,
                    recommendation = saved.getOrNull(4),
                    openedFromHome = saved.getOrNull(5) == "home",
                )
            } ?: StrengthRoute.Calendar
            "edit" -> saved.getOrNull(1)?.let { StrengthRoute.Edit(it) } ?: StrengthRoute.Calendar
            "trend" -> StrengthRoute.Trend(saved.getOrNull(1))
            "insight" -> StrengthRoute.Insight
            else -> StrengthRoute.Calendar
        }
    },
)

/**
 * @param inputRequest ホームの「今日のおすすめ」から届いた、セット入力画面を開く頼み。無ければ null
 * @param onInputRequestHandled [inputRequest] を受け取って画面を切り替えたら呼ぶ（同じ頼みで二度開かないよう消してもらう）
 * @param onBackToHome ホームのおすすめから開いたセット入力画面で「戻る」を押したときと、今日の記録を保存したときに呼ぶ（ホームへ戻してもらう）
 */
@Composable
fun StrengthScreen(
    inputRequest: StrengthInputRequest? = null,
    onInputRequestHandled: () -> Unit = {},
    onBackToHome: () -> Unit = {},
    viewModel: StrengthViewModel = viewModel(),
) {
    val items by viewModel.items.collectAsState()
    val exercises by viewModel.exercises.collectAsState()

    var route by rememberSaveable(stateSaver = StrengthRouteSaver) {
        mutableStateOf<StrengthRoute>(StrengthRoute.Calendar)
    }
    var selectedDate by rememberRecordDate()

    // 画面を切り替えても同じ状態を使い回すので、保存直後のメッセージが遷移先で出せる
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    // 種目の追加・編集・削除の結果は、画面をまたいで同じスナックバーに出す
    LaunchedEffect(Unit) {
        viewModel.messages.collect { snackbarHostState.showSnackbar(it) }
    }

    // ホームのおすすめをタップして来たときは、その種目のセット入力画面を今日の日付で開く。
    // 部位はここでは決めず、表示するときに種目の定義・記録から引く（記録の読み込みが間に合わないことがあるため）
    LaunchedEffect(inputRequest) {
        val request = inputRequest ?: return@LaunchedEffect
        selectedDate = DateUtil.today()
        route = StrengthRoute.Input(
            ref = ExerciseRef(request.ex, part = null),
            recommendation = request.recommendation,
            prefill = request.sets,
            requestId = request.id,
            openedFromHome = true,
        )
        onInputRequestHandled()
    }

    // セット入力画面の「戻る」（Android の戻る・画面左上の戻る）。
    // ホームのおすすめから開いたときはホームへ、筋トレタブの種目選択から開いたときはこれまでどおり種目選択へ戻す。
    // 入力途中の内容は残っていて、開き直すと続きから入力できる（InputDraftStore）
    fun leaveInput(current: StrengthRoute.Input) {
        if (current.openedFromHome) {
            // 次に筋トレタブを開いたときは、いつもどおりカレンダーから始まるようにしておく
            route = StrengthRoute.Calendar
            onBackToHome()
        } else {
            route = StrengthRoute.Picker
        }
    }

    val today = LocalDate.now()
    val selected = remember(selectedDate) {
        runCatching { LocalDate.parse(selectedDate) }.getOrDefault(today)
    }

    BackHandler(enabled = route != StrengthRoute.Calendar) {
        val current = route
        if (current is StrengthRoute.Input) {
            leaveInput(current)
        } else {
            route = StrengthRoute.Calendar
        }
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
            onShowInsight = { route = StrengthRoute.Insight },
            onDeleteRecords = { ids -> viewModel.deleteRecords(ids) },
            onEditRecord = { id -> route = StrengthRoute.Edit(id) },
        )

        StrengthRoute.Picker -> ExercisePickerScreen(
            records = items,
            exercises = exercises,
            today = today,
            snackbarHostState = snackbarHostState,
            onBack = { route = StrengthRoute.Calendar },
            onPick = { ref -> route = StrengthRoute.Input(ref) },
            onAddExercise = { name, part -> viewModel.addExercise(name, part) },
            onEditExercise = { currentName, newName, description, part ->
                viewModel.updateExercise(currentName, newName, description, part)
            },
            onHideExercise = { name, part -> viewModel.hideExercise(name, part) },
        )

        // アプリが作り直された直後は記録の読み込みが終わっていないので、届くまで何も出さない
        is StrengthRoute.Edit -> items.firstOrNull { it.record.id == current.recordId }?.let { original ->
            // カレンダーで選んでいる日とは別に持つ。やめて戻ったときに選択日が動かないようにするため
            var editDate by rememberSaveable(current.recordId) { mutableStateOf(original.record.date) }
            SetInputScreen(
                ref = ExerciseRef(original.record.ex, partOfExercise(listOf(original))),
                date = editDate,
                description = null,
                lastRecord = null,
                lastMemoRecord = null,
                initialSets = original.sets.sortedBy { it.setIndex }.map { set ->
                    SetDraft(
                        weight = set.weight?.let(::inputTextOf).orEmpty(),
                        reps = set.reps?.toString().orEmpty(),
                        rpe = set.rpe?.let(::inputTextOf).orEmpty(),
                    )
                },
                initialMemo = original.record.memo.orEmpty(),
                isEditing = true,
                snackbarHostState = snackbarHostState,
                onDateChange = { editDate = it },
                onBack = { route = StrengthRoute.Calendar },
                onSave = { sets, memo ->
                    val ok = viewModel.update(original, editDate, sets, memo)
                    if (ok) {
                        selectedDate = editDate
                        route = StrengthRoute.Calendar
                    }
                    scope.launch { snackbarHostState.showSnackbar(if (ok) "変更を保存しました" else INVALID_SETS_MESSAGE) }
                },
            )
        }

        is StrengthRoute.Trend -> ExerciseTrendScreen(
            records = items,
            today = today,
            initialExercise = current.ex,
            onBack = { route = StrengthRoute.Calendar },
        )

        StrengthRoute.Insight -> InsightScreen(onBack = { route = StrengthRoute.Calendar })

        is StrengthRoute.Input -> {
            // おすすめから来たときは種目名しか分からないので、種目の定義 → 記録 → プリセットの順に部位を引く。
            // 種目選択から来たときは選んだ部位タブのまま（「その他」で選んだ種目も含めて、これまでどおり）
            val ref = if (current.recommendation != null && current.ref.part == null) {
                current.ref.copy(part = partOfExerciseName(current.ref.ex, exercises, items))
            } else {
                current.ref
            }
            val draft = remember(ref.ex, current.requestId) { viewModel.loadDraft(ref.ex) }
            LaunchedEffect(draft) { draft?.date?.let { selectedDate = it } }
            SetInputScreen(
                ref = ref,
                date = selectedDate,
                description = exercises.firstOrNull { it.name.trim() == ref.ex.trim() }?.description,
                lastRecord = items.firstOrNull { it.record.ex == ref.ex },
                // 直近の記録にメモが無いこともあるので、メモのある一番新しい記録を探して出す
                lastMemoRecord = items.firstOrNull {
                    it.record.ex == ref.ex && !it.record.memo.isNullOrBlank()
                },
                recommendation = current.recommendation,
                initialSets = current.prefill,
                draft = draft,
                onDraftChange = { viewModel.saveDraft(ref.ex, it) },
                restTimer = viewModel.restTimer,
                formKey = current.requestId,
                snackbarHostState = snackbarHostState,
                onDateChange = { selectedDate = it },
                onBack = { leaveInput(current) },
                onSave = { sets, memo ->
                    val ok = viewModel.save(
                        date = selectedDate,
                        exText = ref.ex,
                        part = ref.part,
                        sets = sets,
                        memo = memo,
                    )
                    if (ok) {
                        viewModel.saveDraft(ref.ex, null)
                        if (current.openedFromHome && selectedDate == DateUtil.today()) {
                            // 続けて次のおすすめを選べるようホームへ戻る。保存できたことは、ホームの「✓ 済み」で分かる
                            leaveInput(current)
                            return@SetInputScreen
                        }
                        // 日付を変えて保存したときは「✓ 済み」が付かないので、その日のカレンダーを見せる
                        route = StrengthRoute.Calendar
                    }
                    scope.launch {
                        snackbarHostState.showSnackbar(
                            if (ok) "保存しました"
                            else INVALID_SETS_MESSAGE
                        )
                    }
                },
            )
        }
    }
}
