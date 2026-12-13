package com.hinata.fitlog.ui.home

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.data.JudgmentRules
import com.hinata.fitlog.data.TodayJudgment
import com.hinata.fitlog.data.TodayRecommendationUi
import com.hinata.fitlog.ui.theme.WhimsicalColors
import com.hinata.fitlog.ui.theme.WhimsicalGlassCard
import com.hinata.fitlog.ui.theme.WhimsicalNestedPanel

/**
 * ホーム画面の「今日のおすすめ」。ラズパイの judge.py が毎朝出す判定（コンディション・今日の筋トレ・ラン）を出す。
 * 判定の中身はラズパイ側で決まり、ここでは出すだけ（数字の調整はラズパイの judge_config.py）。
 */
@Composable
fun TodayRecommendationSection(
    ui: TodayRecommendationUi,
    onRefresh: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        val judgment = ui.judgment
        when {
            !ui.configured -> WhimsicalGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        "今日のおすすめ",
                        style = MaterialTheme.typography.titleMedium,
                        color = WhimsicalColors.StarlightText,
                    )
                    MutedText(
                        "設定タブの「ラズパイへの送信」で送り先と合言葉を入れると、ここにラズパイの判定" +
                            "（今日の筋トレ・ラン）が出ます。",
                    )
                }
            }
            judgment == null -> WhimsicalGlassCard(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "今日のおすすめ",
                            style = MaterialTheme.typography.titleMedium,
                            color = WhimsicalColors.StarlightText,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(onClick = onRefresh, enabled = !ui.refreshing) {
                            Text(if (ui.refreshing) "更新中…" else "更新")
                        }
                    }
                    MutedText(
                        ui.message ?: "まだ判定を受け取っていません。家の Wi-Fi で FitLog を開くと取ってきます。",
                    )
                }
            }
            else -> RecommendationCard(judgment, ui, onRefresh)
        }
    }
}

@Composable
private fun RecommendationCard(
    j: TodayJudgment,
    ui: TodayRecommendationUi,
    onRefresh: () -> Unit,
) {
    WhimsicalGlassCard(
        modifier = Modifier.fillMaxWidth(),
        highlighted = true,
    ) {
        Column(
            modifier = Modifier.padding(15.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "今日のおすすめ",
                    style = MaterialTheme.typography.labelMedium,
                    color = WhimsicalColors.DuskMutedText,
                    modifier = Modifier.weight(1f),
                )
                if (ui.configured) {
                    TextButton(onClick = onRefresh, enabled = !ui.refreshing) {
                        Text(
                            if (ui.refreshing) "更新中…" else "更新",
                            color = WhimsicalColors.MoonlightGold,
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

            // コンディション（色だけでなく記号と言葉を並べて伝える）
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusBadge(j.readiness.status)
                Text(
                    "今日は ${j.readiness.label}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = WhimsicalColors.StarlightText,
                )
            }
            j.readiness.flags.forEach {
                Text(
                    "・${it.text}",
                    style = MaterialTheme.typography.bodySmall,
                    color = WhimsicalColors.DuskMutedText,
                )
            }
            j.readiness.notes.forEach { MutedText("※ $it") }

            // 筋トレ＋ランを入れ子パネルにまとめる
            WhimsicalNestedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(
                    modifier = Modifier.padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    SectionLabel("筋トレ")
                    Text(
                        j.strength.message,
                        style = MaterialTheme.typography.titleSmall,
                        color = WhimsicalColors.StarlightText,
                    )
                    j.strength.notes.forEach { MutedText("※ $it") }
                    j.strength.exercises.forEachIndexed { idx, advice ->
                        if (idx > 0) {
                            HorizontalDivider(
                                modifier = Modifier.padding(vertical = 2.dp),
                                color = WhimsicalColors.Hairline,
                            )
                        }
                        ExerciseRow(advice)
                    }

                    HorizontalDivider(
                        modifier = Modifier.padding(vertical = 4.dp),
                        color = WhimsicalColors.Hairline,
                    )

                    SectionLabel("ラン")
                    Text(
                        j.run.message,
                        style = MaterialTheme.typography.bodyLarge,
                        fontWeight = FontWeight.SemiBold,
                        color = WhimsicalColors.StarlightText,
                    )
                    j.run.notes.forEach { MutedText("※ $it") }
                }
            }

            j.deload?.message?.let {
                Text(
                    "デロード：$it",
                    style = MaterialTheme.typography.bodySmall,
                    color = WhimsicalColors.MoonlightGold,
                )
            }

            Text(
                "ラズパイの判定" + (ui.fetchedAtLabel?.let { "（$it に取得）" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = WhimsicalColors.DuskMutedText,
            )
            ui.message?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

/** 種目ごとの今日の目標。例: ラットプルダウン [↑ 重さを上げる] / 52.5kg × 6〜12回 RPE 7〜9 / 前回… */
@Composable
private fun ExerciseRow(e: ExerciseAdvice) {
    val highlight = e.action == "重さを上げる" || e.action == "回数を伸ばす"
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                e.exercise,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                color = WhimsicalColors.StarlightText,
                modifier = Modifier.weight(1f),
            )
            Text(
                JudgmentRules.actionLabel(e.action),
                style = MaterialTheme.typography.labelSmall,
                color = if (highlight) WhimsicalColors.MoonlightGold else WhimsicalColors.DuskMutedText,
                modifier = Modifier
                    .background(
                        color = if (highlight) WhimsicalColors.StatusEasyBg else WhimsicalColors.GlassNested,
                        shape = RoundedCornerShape(50),
                    )
                    .border(
                        width = 1.dp,
                        color = if (highlight) WhimsicalColors.StatusEasyBorder else WhimsicalColors.GlassBorder,
                        shape = RoundedCornerShape(50),
                    )
                    .padding(horizontal = 9.dp, vertical = 3.dp),
            )
        }
        Text(
            e.target + if (e.rpe.isNotBlank()) "　RPE ${e.rpe}" else "",
            style = MaterialTheme.typography.bodyMedium,
            color = WhimsicalColors.StarlightText,
            modifier = Modifier.padding(top = 2.dp),
        )
        val detail = listOf(e.last.takeIf { it.isNotBlank() }?.let { "前回 $it" }, e.reason.takeIf { it.isNotBlank() })
            .filterNotNull()
            .joinToString("・")
        if (detail.isNotEmpty()) MutedText(detail)
    }
}

/**
 * 状態のしるし（✓ 通常・! 控えめ・休 回復・? データなし）。
 * 色は ui/theme/WhimsicalColors に集約し、色だけで伝えないよう横に必ず名前を出す。
 */
@Composable
private fun StatusBadge(status: String) {
    val (bg, border, fg) = when (status) {
        "normal" -> Triple(
            WhimsicalColors.StatusNormalBg,
            WhimsicalColors.StatusNormalBorder,
            WhimsicalColors.StatusNormalFg,
        )
        "easy" -> Triple(
            WhimsicalColors.StatusEasyBg,
            WhimsicalColors.StatusEasyBorder,
            WhimsicalColors.StatusEasyFg,
        )
        "recovery" -> Triple(
            WhimsicalColors.StatusRecoveryBg,
            WhimsicalColors.StatusRecoveryBorder,
            WhimsicalColors.StatusRecoveryFg,
        )
        else -> Triple(
            WhimsicalColors.StatusUnknownBg,
            WhimsicalColors.StatusUnknownBorder,
            WhimsicalColors.StatusUnknownFg,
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
    Text(text, style = MaterialTheme.typography.labelMedium, color = WhimsicalColors.DuskMutedText)
}

@Composable
private fun MutedText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = WhimsicalColors.DuskMutedText)
}
