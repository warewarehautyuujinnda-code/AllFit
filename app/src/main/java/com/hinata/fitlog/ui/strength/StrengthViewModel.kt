package com.hinata.fitlog.ui.strength

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.hinata.fitlog.FitLogApp
import com.hinata.fitlog.data.entity.ExerciseEntity
import com.hinata.fitlog.data.entity.StrengthEntity
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import com.hinata.fitlog.data.entity.WeeklyPlanEntity
import com.hinata.fitlog.data.entity.WeeklyStrengthTargetEntity
import com.hinata.fitlog.data.isoNow
import com.hinata.fitlog.domain.BodyPart
import com.hinata.fitlog.domain.InputDraft
import com.hinata.fitlog.domain.SetValues
import com.hinata.fitlog.domain.StrengthPlanProgress
import com.hinata.fitlog.domain.parseOptionalDouble
import com.hinata.fitlog.domain.parseOptionalInt
import com.hinata.fitlog.domain.parseOptionalRpe
import com.hinata.fitlog.domain.setChangesOf
import com.hinata.fitlog.domain.strengthProgressOf
import com.hinata.fitlog.domain.weekStartOf
import com.hinata.fitlog.domain.weeklyPlanFor
import com.hinata.fitlog.ui.common.currentDateFlow
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * セット入力画面から受け取る、1セット分の入力テキスト。どれも任意で、未入力は空文字。
 * 数値として読めるかどうかは [StrengthViewModel.save] で確かめる。
 */
data class SetDraft(
    val weight: String,
    val reps: String,
    /** RPE（きつさ）。1〜10 */
    val rpe: String = "",
)

/**
 * 筋トレの記録（FR-02）。保存と一覧の取得、種目の定義（説明・一覧からの削除）を担う。
 */
class StrengthViewModel(app: Application) : AndroidViewModel(app) {
    private val repository = (app as FitLogApp).strengthRepository
    private val planRepository = (app as FitLogApp).planRepository
    private val draftStore = (app as FitLogApp).inputDraftStore

    /** セット間の休憩タイマー */
    val restTimer = (app as FitLogApp).restTimer

    /** 保存していない入力途中の内容。無ければ null */
    fun loadDraft(ex: String): InputDraft? = draftStore.load(ex)

    fun saveDraft(ex: String, draft: InputDraft?) = draftStore.save(ex, draft)

    /** 保存済みの記録とセットごとの内訳（日付降順）。DBの変更に追従する */
    val items: StateFlow<List<StrengthRecordWithSets>> = repository.observeAll()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 種目の定義（説明・一覧から削除したかどうか）。DBの変更に追従する */
    val exercises: StateFlow<List<ExerciseEntity>> = repository.observeExercises()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /** 種目の追加・編集・一覧からの削除の結果。画面側でスナックバーに出す */
    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 1)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val currentDate = currentDateFlow()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), LocalDate.now())

    /** 今週の計画。無い週は null */
    private val currentPlan: StateFlow<WeeklyPlanEntity?> = combine(
        planRepository.observeWeeklyPlans(), currentDate,
    ) { plans, date -> weeklyPlanFor(plans, weekStartOf(date)) }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    private val strengthProgress: StateFlow<StrengthPlanProgress?> = combine(
        currentPlan, planRepository.observeStrengthTargets(), items,
    ) { plan, targets, records ->
        plan?.let { strengthProgressOf(targets, records, it.weekStart) }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), null)

    /** 今週の計画のうち、まだ実施していない種目名（種目選択画面のバッジ表示に使う） */
    val pendingExercises: StateFlow<Set<String>> = strengthProgress
        .map { it?.pendingExercises?.toSet() ?: emptySet() }
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /** 今週の計画にある種目ごとの目標(reps/sets)。セット入力画面の目標表示に使う */
    val weekTargets: StateFlow<List<WeeklyStrengthTargetEntity>> = combine(
        currentPlan, planRepository.observeStrengthTargets(),
    ) { plan, targets ->
        plan?.let { p -> targets.filter { it.weekPlanId == p.weekStart } } ?: emptyList()
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    /**
     * 保存する。種目名とセット1件以上は必須。各セットの重量・回数は任意（自重トレ等）。
     * 任意項目は未入力なら null として保存し、入力があるのに数値として読めない場合は
     * 黙って捨てずに保存を失敗させる。
     * @param sets 各セットの重量・回数・RPE の入力テキスト。順番がそのままセットの順になる
     * @param memo その回のメモ（感覚・感想など）。未入力なら null として保存する
     * @return 入力が正しく保存できたら true
     */
    fun save(
        date: String,
        exText: String,
        part: BodyPart?,
        sets: List<SetDraft>,
        memo: String = "",
    ): Boolean {
        val ex = exText.trim()
        if (date.isBlank() || ex.isEmpty() || sets.isEmpty()) return false

        val parsedSets = parseSets(sets) ?: return false

        val record = StrengthEntity(
            date = date,
            ex = ex,
            part = part?.id,
            memo = memo.trim().ifEmpty { null },
            createdAt = isoNow(),
        )
        val setEntities = setChangesOf(record.id, current = emptyList(), edited = parsedSets).upserts

        viewModelScope.launch { repository.save(record, setEntities) }
        return true
    }

    /** 数値として読めない入力が1つでもあれば null */
    private fun parseSets(sets: List<SetDraft>): List<SetValues>? = sets.map { draft ->
        SetValues(
            weight = (parseOptionalDouble(draft.weight) ?: return null).value,
            reps = (parseOptionalInt(draft.reps) ?: return null).value,
            rpe = (parseOptionalRpe(draft.rpe) ?: return null).value,
        )
    }

    /**
     * 保存済みの記録の日付・セット・メモを直す。id・登録日時・種目・部位は元のまま残す
     * （登録日時は「じぶん研究所」が時間帯と順番の判定に使うため）。
     * @return 入力が正しく保存できたら true
     */
    fun update(original: StrengthRecordWithSets, date: String, sets: List<SetDraft>, memo: String): Boolean {
        if (date.isBlank() || sets.isEmpty()) return false
        val parsedSets = parseSets(sets) ?: return false
        val record = original.record.copy(date = date, memo = memo.trim().ifEmpty { null })
        val changes = setChangesOf(record.id, original.sets, parsedSets)
        viewModelScope.launch { repository.update(record, changes) }
        return true
    }

    /**
     * 記録を削除する（FR-05）。
     * 画面では1種目1日分のカードにまとめて出しているため、その元になった複数件を一度に消す。
     */
    fun deleteRecords(ids: List<String>) {
        if (ids.isEmpty()) return
        viewModelScope.launch { repository.deleteRecords(ids) }
    }

    /** 種目を追加する（鉛筆ボタン）。一覧から削除していた種目なら、説明も記録もそのままに再表示する */
    fun addExercise(name: String, part: BodyPart?) {
        viewModelScope.launch { repository.addExercise(name, part?.id) }
    }

    /** 種目名・説明を変更する。名前を変えた場合はこれまでの記録も新しい名前で表示されるようになる */
    fun updateExercise(currentName: String, newName: String, description: String, part: BodyPart?) {
        viewModelScope.launch {
            val saved = repository.updateExercise(
                currentName = currentName,
                newName = newName,
                description = description.trim().ifEmpty { null },
                part = part?.id,
            )
            _messages.emit(
                if (saved) "種目を保存しました"
                else "同じ名前の種目があるため保存できませんでした"
            )
        }
    }

    /**
     * 種目を一覧から削除する。表示から外すだけで、記録・説明・メモはDBにそのまま残る
     * （AGENTS.md の絶対ルール）。
     */
    fun hideExercise(name: String, part: BodyPart?) {
        viewModelScope.launch {
            repository.hideExercise(name, part?.id)
            _messages.emit("「$name」を一覧から削除しました（記録は残っています）")
        }
    }
}
