package com.hinata.fitlog.ui.strength

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalIconToggleButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshots.SnapshotStateList
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.data.RestTimer
import com.hinata.fitlog.data.entity.StrengthRecordWithSets
import com.hinata.fitlog.data.entity.WeeklyStrengthTargetEntity
import com.hinata.fitlog.domain.DraftSet
import com.hinata.fitlog.domain.ExerciseRef
import com.hinata.fitlog.domain.InputDraft
import com.hinata.fitlog.domain.bodyPartLabel
import com.hinata.fitlog.domain.fillFromLast
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.rpeMeaning
import com.hinata.fitlog.ui.common.DatePickerField
import kotlinx.coroutines.flow.drop

/** 入力中の1セット分の状態。重量・回数・RPE はどれも任意 */
private class SetInput(weight: String = "", reps: String = "", rpe: String = "", done: Boolean = false) {
    constructor(draft: DraftSet) : this(draft.weight, draft.reps, draft.rpe, draft.done)

    var weight by mutableStateOf(weight)
    var reps by mutableStateOf(reps)
    var rpe by mutableStateOf(rpe)

    /** 完了の印。保存する記録には入らない */
    var done by mutableStateOf(done)

    fun toDraft() = DraftSet(weight, reps, rpe, done)
}

/**
 * 入力中のセット一覧を Bundle に安全なフラットな文字列リスト（1セット=4要素）として保存する。
 * タブ切替・画面回転・プロセス再生成が起きても、入力途中の重量・回数・RPE が消えないようにする。
 */
private val SetInputsSaver = listSaver<SnapshotStateList<SetInput>, String>(
    save = { list -> list.flatMap { listOf(it.weight, it.reps, it.rpe, it.done.toString()) } },
    restore = { flat ->
        val restored = flat.chunked(4).map { chunk ->
            SetInput(
                weight = chunk.getOrElse(0) { "" },
                reps = chunk.getOrElse(1) { "" },
                rpe = chunk.getOrElse(2) { "" },
                done = chunk.getOrNull(3).toBoolean(),
            )
        }
        (restored.ifEmpty { listOf(SetInput()) }).toMutableStateList()
    },
)

/**
 * 選んだ種目のセットを1行ずつ入れて保存する画面。
 * セットごとに重量・回数を変えられるよう、セットを行として増減できるようにしている。
 * 新しい行を追加すると直前の行の値をコピーするため、値が変わらないセットは
 * そのまま追加するだけで済み、変えたいセットだけをその行で編集すればよい。
 * 重量・回数はいずれも任意（自重トレを記録できるようにするため）。
 * RPE（きつさ）も任意。行を追加したときは重量・回数だけをコピーし、RPE はコピーしない。
 * きつさはセットごとに変わるもので、写した値がそのまま残ると実際とずれた記録になるため。
 *
 * その回のメモも書ける。感覚や感想を種目に紐づけて積み上げていくための欄で、
 * 書き出したJSONにも入るため、あとからAIに渡したときに数字だけでは分からない部分が読める。
 * 種目の説明と前回のメモをここに出しているのは、前回どうだったかを踏まえて書けるようにするため。
 *
 * ホームの「今日のおすすめ」から開いたときは、おすすめの重量・回数を入れたセットの行（[initialSets]）で始まり、
 * おすすめの一言（[recommendation]）を目安として出す。入れてあるのは入力欄の値だけで、保存するまで記録は増えない。
 *
 * @param initialSets 開いたときに入れておくセット。空なら空欄の1行で始まる
 * 入力した内容は、保存するまで途中の内容（[InputDraft]）として残り、開き直すと続きから入力できる。
 *
 * @param draft 前に開いたときの途中の内容。あれば [initialSets] より優先する
 * @param onDraftChange 入力が変わるたびに呼ぶ。最初の状態に戻ったら null
 * @param restTimer 休憩タイマー。null なら、セットの完了とタイマーを出さない
 * @param initialMemo 開いたときに入れておくメモ
 * @param isEditing 保存済みの記録を直すとき true
 * @param formKey 入力欄を入れ直すきっかけ。同じ種目でも、この値が変わると [initialSets] で入れ直す
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SetInputScreen(
    ref: ExerciseRef,
    date: String,
    description: String?,
    lastRecord: StrengthRecordWithSets?,
    lastMemoRecord: StrengthRecordWithSets?,
    weekTarget: WeeklyStrengthTargetEntity?,
    snackbarHostState: SnackbarHostState,
    onDateChange: (String) -> Unit,
    onBack: () -> Unit,
    onSave: (sets: List<SetDraft>, memo: String) -> Unit,
    recommendation: String? = null,
    initialSets: List<SetDraft> = emptyList(),
    initialMemo: String = "",
    isEditing: Boolean = false,
    draft: InputDraft? = null,
    onDraftChange: (InputDraft?) -> Unit = {},
    restTimer: RestTimer? = null,
    formKey: Long = 0L,
) {
    val initial = remember(ref.ex, formKey) {
        InputDraft(
            sets = initialSets.map { DraftSet(it.weight, it.reps, it.rpe) }.ifEmpty { listOf(DraftSet()) },
            memo = initialMemo,
        )
    }
    val sets = rememberSaveable(ref.ex, formKey, saver = SetInputsSaver) {
        (draft ?: initial).sets.map(::SetInput).toMutableStateList()
    }
    var memo by rememberSaveable(ref.ex, formKey) { mutableStateOf((draft ?: initial).memo) }
    var confirmUnfinished by remember { mutableStateOf(false) }

    fun replaceSets(new: List<DraftSet>) {
        sets.clear()
        sets.addAll(new.map(::SetInput))
    }

    fun save(target: List<SetInput>) = onSave(target.map { SetDraft(it.weight, it.reps, it.rpe) }, memo)

    val currentDate by rememberUpdatedState(date)
    LaunchedEffect(ref.ex, formKey) {
        snapshotFlow { InputDraft(sets.map { it.toDraft() }, memo, currentDate) }
            // 開いただけでは残さない
            .drop(1)
            .collect { onDraftChange(it.takeIf { now -> now.copy(date = null) != initial }) }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(bodyPartColor(ref.part))
                        )
                        Text(if (isEditing) "${ref.ex} を編集" else ref.ex, modifier = Modifier.padding(start = 8.dp))
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .imePadding()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
        ) {
            Text(
                "部位: ${bodyPartLabel(ref.part)}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            if (!description.isNullOrBlank()) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (lastRecord != null) {
                Text(
                    "前回(${lastRecord.record.date}): ${describeRecord(lastRecord)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            val lastMemo = lastMemoRecord?.record?.memo
            if (!lastMemo.isNullOrBlank()) {
                Text(
                    "前回のメモ(${lastMemoRecord.record.date}): $lastMemo",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (weekTarget != null) {
                Text(
                    "今週の目標: ${describeTarget(weekTarget)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }

            if (!recommendation.isNullOrBlank()) {
                Text(
                    "今日のおすすめ: $recommendation",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(top = 4.dp),
                )
                if (draft == null && initialSets.any { it.weight.isNotBlank() || it.reps.isNotBlank() }) {
                    Text(
                        "おすすめの重量・回数を入れてあります。実際にやった内容に直してから保存してください",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
            }

            Text(
                "重量・回数・RPE は空欄のままでも記録できます（自重トレなど）",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )

            if (draft != null) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "前に入力した途中の内容から続けています",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = {
                        replaceSets(initial.sets)
                        memo = initial.memo
                    }) { Text("最初からやり直す") }
                }
            }

            DatePickerField(
                value = date,
                onValueChange = onDateChange,
                modifier = Modifier.padding(top = 16.dp),
            )

            if (!isEditing && !lastRecord?.sets.isNullOrEmpty()) {
                OutlinedButton(
                    onClick = { replaceSets(fillFromLast(sets.map { it.toDraft() }, lastRecord!!.sets)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                ) { Text("前回と同じ重量・回数を入れる") }
            }

            if (restTimer != null) {
                RestTimerBar(restTimer, modifier = Modifier.padding(top = 12.dp))
                Text(
                    "セットの番号を押すと完了（✓）になり、休憩を計り始めます",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            RpeGuideBar(modifier = Modifier.padding(top = 12.dp))

            sets.forEachIndexed { index, set ->
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 16.dp),
                ) {
                    if (restTimer != null) {
                        FilledTonalIconToggleButton(
                            checked = set.done,
                            onCheckedChange = { done ->
                                set.done = done
                                if (done) restTimer.start()
                            },
                            modifier = Modifier
                                .padding(end = 4.dp)
                                .size(40.dp)
                                .semantics { contentDescription = "${index + 1}セット目を完了にする" },
                        ) { Text(if (set.done) "✓" else "${index + 1}") }
                    } else {
                        Text(
                            "${index + 1}",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(end = 8.dp),
                        )
                    }
                    OutlinedTextField(
                        value = set.weight,
                        onValueChange = { set.weight = it },
                        label = { Text("重量 (kg)") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        value = set.reps,
                        onValueChange = { set.reps = it },
                        label = { Text("回数") },
                        placeholder = {
                            val targetReps = weekTarget?.targetReps
                            if (index == 0 && targetReps != null) {
                                Text(targetReps.toString())
                            }
                        },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier
                            .weight(1f)
                            .padding(start = 8.dp),
                    )
                    OutlinedTextField(
                        value = set.rpe,
                        onValueChange = { set.rpe = it },
                        label = { Text("RPE") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        modifier = Modifier
                            .weight(0.8f)
                            .padding(start = 8.dp),
                    )
                    IconButton(
                        onClick = { sets.removeAt(index) },
                        enabled = sets.size > 1,
                    ) {
                        Icon(
                            Icons.Outlined.DeleteOutline,
                            contentDescription = "${index + 1}セット目を削除",
                        )
                    }
                }
                rpeMeaning(set.rpe)?.let { meaning ->
                    Text(
                        "RPE ${set.rpe.trim()} ＝ $meaning",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.primary,
                        textAlign = TextAlign.End,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 2.dp, end = 48.dp),
                    )
                }
            }

            OutlinedButton(
                onClick = {
                    val last = sets.last()
                    sets.add(SetInput(weight = last.weight, reps = last.reps))
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
            ) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Text("セットを追加", modifier = Modifier.padding(start = 4.dp))
            }

            OutlinedTextField(
                value = memo,
                onValueChange = { memo = it },
                label = { Text("メモ（任意）") },
                placeholder = { Text("例: 肩甲骨を寄せる意識がつかめた。最後の2セットは肘が開きがち") },
                supportingText = { Text("その日の感覚・フォームで意識したこと・調子など") },
                minLines = 3,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            )

            Button(
                onClick = { if (sets.any { it.done } && sets.any { !it.done }) confirmUnfinished = true else save(sets) },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            ) {
                Text(if (isEditing) "変更を保存" else "保存")
            }
        }
    }

    // おすすめや前回の内容を入れたまま、やらなかったセットまで記録しないように確かめる
    if (confirmUnfinished) {
        val finished = sets.filter { it.done }
        AlertDialog(
            onDismissRequest = { confirmUnfinished = false },
            title = { Text("完了にしていないセットがあります") },
            text = { Text("${sets.size}セットのうち、完了にしたのは${finished.size}セットです。") },
            confirmButton = {
                TextButton(onClick = {
                    confirmUnfinished = false
                    save(finished)
                }) { Text("完了した${finished.size}セットだけ保存") }
            },
            dismissButton = {
                TextButton(onClick = {
                    confirmUnfinished = false
                    save(sets)
                }) { Text("すべて保存") }
            },
        )
    }
}

/** セットごとの「重量kg×回数」と RPE を並べて表示する。重量・回数・RPE がすべて未入力のセットは "-" になる */
private fun describeRecord(record: StrengthRecordWithSets): String {
    val detail = record.sets.sortedBy { it.setIndex }.joinToString(" / ") { set ->
        val amount = listOfNotNull(
            set.weight?.let { "${formatAmount(it)}kg" },
            set.reps?.let { "${it}回" },
        ).joinToString("×")
        val rpe = set.rpe?.let { "RPE${formatAmount(it)}" }
        listOfNotNull(amount.ifEmpty { null }, rpe).joinToString(" ").ifEmpty { "-" }
    }
    return detail.ifEmpty { "記録あり" }
}

/** 目標の「回数×セット数」を表示用に整形する */
private fun describeTarget(target: WeeklyStrengthTargetEntity): String {
    val reps = target.targetReps?.let { "${it}回" }
    val sets = target.targetSets?.let { "${it}セット" }
    return listOfNotNull(reps, sets).joinToString("×").ifEmpty { "設定あり" }
}
