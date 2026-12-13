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
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.data.JudgmentRules
import com.hinata.fitlog.data.TodayJudgment
import com.hinata.fitlog.data.TodayRecommendationUi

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
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "今日のおすすめ",
                style = MaterialTheme.typography.titleLarge,
                modifier = Modifier.weight(1f),
            )
            if (ui.configured) {
                TextButton(onClick = onRefresh, enabled = !ui.refreshing) {
                    Text(if (ui.refreshing) "更新中…" else "更新")
                }
            }
        }

        val judgment = ui.judgment
        when {
            !ui.configured -> MutedText(
                "設定タブの「ラズパイへの送信」で送り先と合言葉を入れると、ここにラズパイの判定" +
                    "（今日の筋トレ・ラン）が出ます。",
            )
            judgment == null -> MutedText(
                ui.message ?: "まだ判定を受け取っていません。家の Wi-Fi で FitLog を開くと取ってきます。",
            )
            else -> RecommendationCard(judgment, ui)
        }
    }
}

@Composable
private fun RecommendationCard(j: TodayJudgment, ui: TodayRecommendationUi) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (!ui.isToday) {
                // ジムなど家の外で、前の日の判定しか持っていないとき。古い目標で動かないよう、いちばん上で知らせる
                Text(
                    "※ ${ui.dateLabel ?: "前"} の判定です（今日の判定ではありません）。家の Wi-Fi で開くと更新されます",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }

            // コンディション
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                StatusBadge(j.readiness.status)
                Text(
                    "今日は ${j.readiness.label}",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                )
            }
            j.readiness.flags.forEach { Text("・${it.text}", style = MaterialTheme.typography.bodySmall) }
            j.readiness.notes.forEach { MutedText("※ $it") }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // 筋トレ
            SectionLabel("筋トレ")
            Text(j.strength.message, style = MaterialTheme.typography.titleMedium)
            j.strength.notes.forEach { MutedText("※ $it") }
            j.strength.exercises.forEach { ExerciseRow(it) }

            HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))

            // ラン
            SectionLabel("ラン")
            Text(j.run.message, style = MaterialTheme.typography.bodyLarge)
            j.run.notes.forEach { MutedText("※ $it") }

            j.deload?.message?.let {
                HorizontalDivider(modifier = Modifier.padding(vertical = 4.dp))
                Text("デロード：$it", style = MaterialTheme.typography.bodySmall)
            }

            Text(
                "ラズパイの判定" + (ui.fetchedAtLabel?.let { "（$it に取得）" } ?: ""),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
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
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                e.exercise,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.weight(1f),
            )
            Text(
                JudgmentRules.actionLabel(e.action),
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(50))
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            )
        }
        Text(
            e.target + if (e.rpe.isNotBlank()) "　RPE ${e.rpe}" else "",
            style = MaterialTheme.typography.bodyLarge,
        )
        val detail = listOf(e.last.takeIf { it.isNotBlank() }?.let { "前回 $it" }, e.reason.takeIf { it.isNotBlank() })
            .filterNotNull()
            .joinToString("・")
        if (detail.isNotEmpty()) MutedText(detail)
    }
}

/**
 * 状態のしるし（✓ 通常・! 控えめ・休 回復・? データなし）。
 * 色はラズパイのグラフ画面と同じ。色だけで伝えないよう、横に必ず名前を出す。
 */
@Composable
private fun StatusBadge(status: String) {
    val (bg, fg) = when (status) {
        "normal" -> Color(0xFF0AAC23) to Color.White
        "easy" -> Color(0xFFFBB315) to Color(0xFF0B0B0B)
        "recovery" -> Color(0xFFDC3C3D) to Color.White
        else -> Color(0xFF8A8A8A) to Color.White
    }
    Box(
        modifier = Modifier
            .size(28.dp)
            .background(bg, CircleShape)
            // 読み上げでは横の「今日は 〇〇」を読めば足りるので、しるし自体は読ませない
            .clearAndSetSemantics { },
        contentAlignment = Alignment.Center,
    ) {
        Text(JudgmentRules.glyphOf(status), color = fg, fontSize = 14.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(text, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun MutedText(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
