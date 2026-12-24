package com.hinata.fitlog.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.data.JudgmentRules
import com.hinata.fitlog.data.MENU_EASY
import com.hinata.fitlog.data.MENU_NORMAL
import com.hinata.fitlog.data.TodayJudgment
import com.hinata.fitlog.data.TodayRecommendationUi
import com.hinata.fitlog.domain.MENU_MINUTES
import com.hinata.fitlog.domain.MenuChoice
import com.hinata.fitlog.domain.PlannedExercise
import com.hinata.fitlog.domain.TodayMenu
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import com.hinata.fitlog.ui.theme.EspressoNestedPanel

/**
 * ホーム画面の「今日のおすすめ」。ラズパイの judge.py が毎朝出す判定（コンディション・今日の筋トレ・ラン）を出す。
 * 判定の中身はラズパイ側で決まり、ここでは出すだけ（数字の調整はラズパイの judge_config.py）。
 * 部位・時間・調子は本人が選び直せる（[MenuChooser]、当てはめ方は domain/TodayMenu.kt）。
 *
 * @param doneToday 今日もう記録した種目の名前。「✓ 済み」を付ける
 * @param onExerciseClick 筋トレのおすすめ種目をタップしたとき。その種目の記録画面を、おすすめを入れた状態で開く
 */
@Composable
fun TodayRecommendationSection(
    ui: TodayRecommendationUi,
    onRefresh: () -> Unit,
    onExerciseClick: (ExerciseAdvice) -> Unit = {},
    menu: TodayMenu? = null,
    doneToday: Set<String> = emptySet(),
    onMenuChoice: (MenuChoice) -> Unit = {},
) {
    val judgment = ui.judgment
    when {
        !ui.configured -> EspressoCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    "今日のおすすめ",
                    style = MaterialTheme.typography.titleMedium,
                    color = EspressoColors.CreamText,
                )
                MutedText(
                    "設定タブの「ラズパイへの送信」で送り先と合言葉を入れると、ここにラズパイの判定" +
                        "（今日の筋トレ・ラン）が出ます。",
                )
            }
        }
        judgment == null -> EspressoCard(modifier = Modifier.fillMaxWidth()) {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        "今日のおすすめ",
                        style = MaterialTheme.typography.titleMedium,
                        color = EspressoColors.CreamText,
                        modifier = Modifier.weight(1f),
                    )
                    TextButton(onClick = onRefresh, enabled = !ui.refreshing) {
                        Text(
                            if (ui.refreshing) "更新中…" else "更新",
                            color = EspressoColors.SandGold,
                        )
                    }
                }
                MutedText(
                    ui.message ?: "まだ判定を受け取っていません。家の Wi-Fi で FitLog を開くと取ってきます。",
                )
            }
        }
        else -> RecommendationCard(judgment, ui, menu, doneToday, onRefresh, onExerciseClick, onMenuChoice)
    }
}

@Composable
private fun RecommendationCard(
    j: TodayJudgment,
    ui: TodayRecommendationUi,
    menu: TodayMenu?,
    doneToday: Set<String>,
    onRefresh: () -> Unit,
    onExerciseClick: (ExerciseAdvice) -> Unit,
    onMenuChoice: (MenuChoice) -> Unit,
) {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                StatusBadge(j.readiness.status)
                Text(
                    "今日は ${j.readiness.label}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = EspressoColors.CreamText,
                    modifier = Modifier
                        .weight(1f)
                        .padding(start = 8.dp),
                )
                if (ui.configured) {
                    TextButton(onClick = onRefresh, enabled = !ui.refreshing) {
                        Text(
                            if (ui.refreshing) "更新中…" else "更新",
                            color = EspressoColors.SandGold,
                        )
                    }
                }
            }

            if (!ui.isToday) {
                // ジムなど家の外で、前の日の判定しか持っていないとき。古い目標で動かないよう、いちばん上で知らせる
                Text(
                    "※ ${ui.dateLabel ?: "前"} の判定です（今日の判定ではありません）。家の Wi-Fi で開くと更新されます",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            j.readiness.flags.forEach {
                Text(
                    "・${it.text}",
                    style = MaterialTheme.typography.bodySmall,
                    color = EspressoColors.StoneMutedText,
                )
            }
            j.readiness.notes.forEach { MutedText("※ $it") }

            EspressoNestedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionLabel("筋トレ")
                    Text(
                        menu?.message ?: j.strength.message,
                        style = MaterialTheme.typography.titleSmall,
                        color = EspressoColors.CreamText,
                    )
                    if (menu != null) {
                        MenuChooser(menu, onMenuChoice)
                    } else if (j.strength.options == null && !j.strength.done) {
                        MutedText("部位と時間を選べるようにするには、ラズパイの fitlog-server を v12 にしてください")
                    }
                    (menu?.notes ?: j.strength.notes).forEach { MutedText("※ $it") }
                    val exercises = menu?.exercises ?: j.strength.exercises.map { PlannedExercise(it) }
                    exercises.forEachIndexed { idx, planned ->
                        val advice = planned.advice
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = EspressoColors.Hairline,
                            )
                        }
                        ExerciseRow(planned, done = advice.exercise.trim() in doneToday, onClick = { onExerciseClick(advice) })
                    }
                    menu?.removed?.takeIf { it.isNotEmpty() }?.let {
                        MutedText("時間に合わせて外した種目: ${it.joinToString("・")}")
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = EspressoColors.Hairline,
                    )

                    SectionLabel("ラン")
                    val run = menu?.run ?: j.run
                    Text(
                        run.message,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = EspressoColors.CreamText,
                    )
                    run.notes.forEach { MutedText("※ $it") }
                }
            }

            j.deload?.message?.let {
                Text(
                    "デロード：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = EspressoColors.SandGoldSoftText,
                )
            }

            Text(
                "今日のおすすめ · ラズパイの判定" + (ui.fetchedAtLabel?.let { "（$it 取得）" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = EspressoColors.StoneMutedText,
            )
            ui.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** 部位・時間・調子を選ぶところ。選ぶとその場でメニューが変わる（ラズパイにつながっていなくてもよい） */
@Composable
private fun MenuChooser(menu: TodayMenu, onChoice: (MenuChoice) -> Unit) {
    val choice = menu.choice
    ChipRow("部位") {
        menu.options.forEach { option ->
            ChoiceChip(
                text = option.label + if (option.recommended) " ★" else "",
                selected = option.day == menu.selectedDay,
                onClick = { onChoice(choice.copy(day = option.day)) },
            )
        }
    }
    if (menu.selectedDay != null) {
        ChipRow("時間") {
            (listOf<Int?>(null) + MENU_MINUTES).forEach { minutes ->
                ChoiceChip(
                    text = minutes?.let { "${it}分" } ?: "いつもどおり",
                    selected = minutes == choice.minutes,
                    onClick = { onChoice(choice.copy(minutes = minutes)) },
                )
            }
        }
        ChipRow("調子") {
            listOf(MENU_NORMAL to "ふつう", MENU_EASY to "軽め").forEach { (id, label) ->
                ChoiceChip(
                    text = label,
                    selected = id == menu.intensity,
                    onClick = { onChoice(choice.copy(intensity = id)) },
                )
            }
        }
        menu.summary?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = EspressoColors.SandGoldSoftText)
        }
    }
    if (choice != MenuChoice()) {
        TextButton(onClick = { onChoice(MenuChoice()) }) {
            Text("おすすめに戻す", color = EspressoColors.SandGold)
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ChipRow(label: String, chips: @Composable () -> Unit) {
    Row {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = EspressoColors.StoneMutedText,
            modifier = Modifier.padding(top = 16.dp, end = 8.dp),
        )
        // 選択肢が隠れないよう、入りきらない分は折り返す
        FlowRow(
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) { chips() }
    }
}

@Composable
private fun ChoiceChip(text: String, selected: Boolean, onClick: () -> Unit) {
    FilterChip(
        selected = selected,
        onClick = onClick,
        // 色だけで伝えないよう、選んでいるものには ✓ を付ける
        label = { Text(if (selected) "✓ $text" else text) },
        colors = FilterChipDefaults.filterChipColors(
            labelColor = EspressoColors.CreamText,
            selectedContainerColor = EspressoColors.SandGoldSoft,
            selectedLabelColor = EspressoColors.SandGoldSoftText,
        ),
    )
}

/**
 * 種目ごとの今日の目標。例: ラットプルダウン [↑ 重さを上げる] › / 52.5kg × 6〜12回 RPE 7〜9 / 前回…
 * 行全体をタップすると、その種目の記録画面がおすすめを入れた状態で開く（右端の › がそのしるし）。
 */
@Composable
private fun ExerciseRow(planned: PlannedExercise, done: Boolean, onClick: () -> Unit) {
    val e = planned.advice
    val highlight = !done && (e.action == "重さを上げる" || e.action == "回数を伸ばす")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(8.dp))
            .clickable(onClickLabel = "記録画面を開く", onClick = onClick)
            .padding(vertical = 3.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                e.exercise,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = EspressoColors.CreamText,
                modifier = Modifier.weight(1f),
            )
            Text(
                if (done) "✓ 済み" else JudgmentRules.actionLabel(e.action),
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) EspressoColors.SandGoldSoftText else EspressoColors.StoneMutedText,
                modifier = Modifier
                    .background(
                        color = if (highlight) EspressoColors.SandGoldSoft else EspressoColors.Surface,
                        shape = RoundedCornerShape(50),
                    )
                    .border(
                        width = 1.dp,
                        color = if (highlight) EspressoColors.SandGoldSoftBorder else EspressoColors.Border,
                        shape = RoundedCornerShape(50),
                    )
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            )
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                // 読み上げでは行の「記録画面を開く」で伝わるので、矢印自体は読ませない
                contentDescription = null,
                tint = EspressoColors.StoneMutedText,
                modifier = Modifier
                    .padding(start = 2.dp)
                    .size(20.dp),
            )
        }
        Text(
            e.target + (e.sets?.let { "　${it}セット" } ?: "") + if (e.rpe.isNotBlank()) "　RPE ${e.rpe}" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = EspressoColors.CreamText,
            modifier = Modifier.padding(top = 2.dp),
        )
        val detail = listOf(e.last.takeIf { it.isNotBlank() }?.let { "前回 $it" }, e.reason.takeIf { it.isNotBlank() })
            .filterNotNull()
            .joinToString("・")
        if (detail.isNotEmpty()) MutedText(detail)
        planned.change?.let { MutedText(it) }
    }
}

/**
 * 状態のしるし（✓ 通常・! 控えめ・休 回復・? データなし）。
 * 色は EspressoColors に集約し、色だけで伝えないよう横に必ず名前を出す。
 */
@Composable
private fun StatusBadge(status: String) {
    val (bg, border, fg) = when (status) {
        "normal" -> Triple(
            EspressoColors.StatusNormalBg,
            EspressoColors.StatusNormalBorder,
            EspressoColors.StatusNormalFg,
        )
        "easy" -> Triple(
            EspressoColors.StatusEasyBg,
            EspressoColors.StatusEasyBorder,
            EspressoColors.StatusEasyFg,
        )
        "recovery" -> Triple(
            EspressoColors.StatusRecoveryBg,
            EspressoColors.StatusRecoveryBorder,
            EspressoColors.StatusRecoveryFg,
        )
        else -> Triple(
            EspressoColors.StatusUnknownBg,
            EspressoColors.StatusUnknownBorder,
            EspressoColors.StatusUnknownFg,
        )
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(bg, CircleShape)
            .border(1.dp, border, CircleShape)
            // 読み上げでは横の「今日は 〇〇」を読めば足りるので、しるし自体は読ませない
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(JudgmentRules.glyphOf(status), color = fg, fontSize = 13.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = EspressoColors.StoneMutedText)
}

@Composable
private fun MutedText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = EspressoColors.StoneMutedText)
}
