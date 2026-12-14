package com.hinata.fitlog.ui.running

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.data.GoogleHealthExercise
import com.hinata.fitlog.data.GoogleHealthRules
import com.hinata.fitlog.data.entity.RunningEntity
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.formatPace
import com.hinata.fitlog.ui.theme.EspressoColors
import kotlin.math.roundToInt

/**
 * Google Health にだけあるラン（Fitbit Air などの記録）の詳細。
 * ラズパイの写しなので、FitLog では消したりメモを書いたりはできない。経路・1分ごとの内訳も持っていない。
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GoogleHealthRunDetailScreen(
    run: GoogleHealthExercise,
    record: RunningEntity,
    onBack: () -> Unit,
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(record.date) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                GoogleHealthStat(label = "距離", value = "${formatAmount(record.dist)} km")
                GoogleHealthStat(label = "時間", value = record.min?.let { "${formatAmount(it)} 分" } ?: "—")
                GoogleHealthStat(
                    label = "平均ペース",
                    value = formatPace(record.dist, record.min)?.let { "$it /km" } ?: "—",
                )
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                GoogleHealthStat(label = "消費カロリー", value = run.kcal?.let { "${it.roundToInt()} kcal" } ?: "—")
                GoogleHealthStat(label = "平均心拍", value = run.avgHr?.let { "$it bpm" } ?: "—")
                GoogleHealthStat(label = "時刻", value = timeRangeOf(run) ?: "—")
            }

            HorizontalDivider(modifier = Modifier.padding(vertical = 16.dp))

            Text(
                listOfNotNull("Google Health の記録", run.title?.ifBlank { null }).joinToString("・"),
                style = MaterialTheme.typography.titleSmall,
            )
            Text(
                "Fitbit Air などが Google Health に記録したランを、ラズパイ経由で表示しています。" +
                    "FitLog では消せません。Google Health で消すと、次に更新したときにここからも消えます。",
                style = MaterialTheme.typography.bodySmall,
                color = EspressoColors.StoneMutedText,
                modifier = Modifier.padding(top = 4.dp),
            )
        }
    }
}

/** 「7:00〜7:30」。読めなければ null */
private fun timeRangeOf(run: GoogleHealthExercise): String? {
    val start = GoogleHealthRules.clockLabel(run.startAt) ?: return null
    val end = GoogleHealthRules.clockLabel(run.endAt) ?: return start
    return "$start〜$end"
}

@Composable
private fun GoogleHealthStat(label: String, value: String) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Text(value, style = MaterialTheme.typography.titleLarge)
    }
}
