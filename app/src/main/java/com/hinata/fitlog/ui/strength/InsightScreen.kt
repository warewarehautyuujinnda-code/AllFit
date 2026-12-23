package com.hinata.fitlog.ui.strength

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.hinata.fitlog.domain.InsightFinding
import com.hinata.fitlog.domain.InsightGroup
import com.hinata.fitlog.domain.InsightVerdict
import com.hinata.fitlog.domain.formatDelta
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import com.hinata.fitlog.ui.theme.EspressoNestedPanel

/** じぶん研究所（FR-17）。論文で言われていることと、自分の記録での結果を並べて出す */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun InsightScreen(onBack: () -> Unit, viewModel: InsightViewModel = viewModel()) {
    val ui by viewModel.ui.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("じぶん研究所") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { innerPadding ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Muted("論文で言われていることが自分にも当てはまるかを、自分の記録で確かめます。")
            }
            if (ui.loading) {
                item { Muted("計算しています…") }
            }
            ui.nextExperiment?.let { next ->
                item { NextExperimentCard(next) }
            }
            items(ui.findings, key = { it.factor.name }) { FindingCard(it) }
            item {
                Muted(
                    "％は、その日の推定1RMが同じ種目の前後の回の平均よりどれだけ高いか・低いかです。" +
                        "だんだん強くなっている分は除いてあります。重量と回数のある記録だけを使います。\n" +
                        "記録を見比べた結果なので、原因とは限りません（例: よく眠れた日と重なっていただけ）。" +
                        "痛みや体調不良があるときは、この結果より体の感覚を優先してください。",
                )
            }
        }
    }
}

@Composable
private fun NextExperimentCard(finding: InsightFinding) {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                "次の実験",
                style = MaterialTheme.typography.labelLarge,
                color = EspressoColors.SandGold,
            )
            Text(finding.factor.experiment, style = MaterialTheme.typography.titleSmall)
            Muted(
                if (finding.verdict == InsightVerdict.HINT) {
                    "「${finding.factor.title}」に気配があります。回数を増やすと、偶然かどうかが分かります。"
                } else {
                    "「${finding.factor.title}」が、結論にいちばん近い条件です。"
                },
            )
        }
    }
}

@Composable
private fun FindingCard(finding: InsightFinding) {
    val uriHandler = LocalUriHandler.current
    val decided = finding.verdict == InsightVerdict.LIKELY || finding.verdict == InsightVerdict.HINT
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(
                "${finding.verdict.glyph} ${finding.verdict.label}",
                style = MaterialTheme.typography.labelLarge,
                color = if (decided) EspressoColors.SandGold else EspressoColors.StoneMutedText,
            )
            Text(finding.factor.title, style = MaterialTheme.typography.titleMedium)
            EspressoNestedPanel(modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Muted("自分の記録")
                    if (finding.a.count + finding.b.count == 0) {
                        Text("使える記録がまだありません", style = MaterialTheme.typography.bodyMedium)
                    } else {
                        // 結論が出ていないうちは平均を出さない。少ない回数の差を信じてしまわないため
                        val showMean = finding.verdict != InsightVerdict.NOT_ENOUGH
                        GroupRow(finding.a, showMean)
                        GroupRow(finding.b, showMean)
                        finding.note?.let { Muted(it) }
                    }
                }
            }
            Muted("論文では: ${finding.factor.claim}")
            TextButton(
                onClick = { runCatching { uriHandler.openUri(finding.factor.url) } },
                contentPadding = PaddingValues(0.dp),
            ) {
                Text(finding.factor.source, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun GroupRow(group: InsightGroup, showMean: Boolean) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            "${group.label}（${group.count}回）",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        if (showMean && group.meanPct != null) {
            Text(
                "${formatDelta(group.meanPct)}%",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Bold,
            )
        }
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = EspressoColors.StoneMutedText)
}
