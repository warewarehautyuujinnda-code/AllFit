package com.hinata.fitlog.ui.running

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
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
import com.hinata.fitlog.domain.InsightGroup
import com.hinata.fitlog.domain.InsightVerdict
import com.hinata.fitlog.domain.LIMIT_MIN_RUNS
import com.hinata.fitlog.domain.LegRunFinding
import com.hinata.fitlog.domain.METER_MIN_RUNS
import com.hinata.fitlog.domain.RunningMeter
import com.hinata.fitlog.domain.RunningMeterStatus
import com.hinata.fitlog.domain.TodayLimit
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.formatDelta
import com.hinata.fitlog.domain.formatKm
import com.hinata.fitlog.domain.formatPace
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import com.hinata.fitlog.ui.theme.EspressoNestedPanel

/** 走力の計算に使えるランの条件（[com.hinata.fitlog.domain.heartRateRunsOf]） */
private const val USABLE_RUN = "屋外・心拍付き・15分以上・休みが1割以内"

/** ラン研究所（FR-19）。走力の変化・今日の上限・脚トレの影響を、論文と並べて出す */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RunningInsightScreen(onBack: () -> Unit, viewModel: RunningInsightViewModel = viewModel()) {
    val ui by viewModel.ui.collectAsState()

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("ラン研究所") },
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
            item { Muted("論文で言われていることを、自分のランで確かめます。") }
            if (ui.loading) {
                item { Muted("計算しています…") }
            }
            ui.insights?.let { insights ->
                item { MeterCard(insights.meter) }
                item { LimitCard(insights.limit) }
                item { LegCard(insights.leg) }
                if (insights.leg.verdict == InsightVerdict.NOT_ENOUGH || insights.leg.verdict == InsightVerdict.HINT) {
                    item { NextExperimentCard() }
                }
                item { Muted("記録を見比べた結果なので、原因とは限りません。") }
            }
        }
    }
}

@Composable
private fun MeterCard(meter: RunningMeter) {
    val (label, decided) = when (meter.status) {
        RunningMeterStatus.UP -> "↑ 上がっています" to true
        RunningMeterStatus.DOWN -> "↓ 下がっています" to true
        RunningMeterStatus.UNCLEAR -> "– はっきりした変化は見えません" to false
        RunningMeterStatus.DIFFERENT_EFFORT -> "… 走る強さが違うので、まだ比べられません" to false
        RunningMeterStatus.NOT_ENOUGH -> "… 記録をためている途中" to false
        RunningMeterStatus.NO_HEART_RATE -> "… まだ使えるランがありません" to false
    }
    LabCard(title = "走力メーター", status = label, highlight = decided) {
        EspressoNestedPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val recent = meter.recent.paceSecondsPerKm?.let(::paceLabel)
                val previous = meter.previous.paceSecondsPerKm?.let(::paceLabel)
                if (recent != null && previous != null) {
                    Text("心拍${meter.referenceHr}のとき $recent", style = MaterialTheme.typography.titleMedium)
                    Muted("その前の4週は $previous")
                }
                if (meter.status == RunningMeterStatus.NO_HEART_RATE) {
                    Muted("Google Health のランのうち、次に当てはまるものが使えます: $USABLE_RUN")
                } else {
                    Muted("使ったラン: 直近4週 ${meter.recent.count}回・その前の4週 ${meter.previous.count}回")
                }
                if (meter.status == RunningMeterStatus.NOT_ENOUGH) {
                    Muted("4週ごとに${METER_MIN_RUNS}回以上で比べられます。使えるラン: $USABLE_RUN、心拍がふだんと大きく違わない")
                }
            }
        }
        Muted(
            if (meter.status == RunningMeterStatus.DOWN) {
                "暑くなった、坂が増えた、だけでも悪く出ます。"
            } else {
                "涼しくなった、コースが平らになった、だけでも良く出ます。"
            } +
                "論文の考え方を参考にした簡易版で、論文の指数とは式が違います。",
        )
        Paper(
            claim = "心拍と速さから出した指数の変化は、最大酸素摂取量などの変化と中くらいに関係していた",
            source = "Vesterinen ほか 2014（市民ランナー45人）",
            url = "https://pubmed.ncbi.nlm.nih.gov/24345970/",
        )
    }
}

private fun paceLabel(secondsPerKm: Double): String? = formatPace(1.0, secondsPerKm / 60.0)?.let { "$it/km" }

@Composable
private fun LimitCard(limit: TodayLimit) {
    LabCard(title = "今日の上限（1回の距離）") {
        EspressoNestedPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                val km = limit.limitKm
                val longest = limit.longestKm
                if (km != null && longest != null) {
                    Text("${formatAmount(km)} km", style = MaterialTheme.typography.titleLarge)
                    Muted("直近30日の最長 ${formatKm(longest)} km + 10%")
                } else {
                    Text(
                        "直近30日のランが少ないので、目安を出せません（あと${LIMIT_MIN_RUNS - limit.runCount}回）",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                if (limit.exceeded) {
                    Text(
                        "! 今日のラン ${formatKm(limit.todayKm ?: 0.0)} km は、この目安を超えています",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error,
                    )
                }
            }
        }
        Muted(
            "ここまで走ろうという目標ではありません。上限内でも、けがをしないとは限りません。" +
                "痛みがあれば休んでください。",
        )
        Paper(
            claim = "1回の距離が直近30日の最長を10%超えると、使いすぎによる故障の発生率が高かった",
            source = "Schuster Brandt Frandsen ほか 2025（5,205人の追跡）",
            url = "https://pubmed.ncbi.nlm.nih.gov/40623829/",
        )
    }
}

@Composable
private fun LegCard(finding: LegRunFinding) {
    val decided = finding.verdict == InsightVerdict.LIKELY || finding.verdict == InsightVerdict.HINT
    LabCard(
        title = "脚トレのあとのラン",
        status = "${finding.verdict.glyph} ${finding.verdict.label}",
        highlight = decided,
    ) {
        EspressoNestedPanel(modifier = Modifier.fillMaxWidth()) {
            Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                finding.summary?.let { Text(it, style = MaterialTheme.typography.titleSmall) }
                GroupRow(finding.after)
                GroupRow(finding.others)
                finding.note?.let { Muted(it) }
            }
        }
        if (finding.after.meanPct != null) {
            Muted("％は、同じ心拍に換算した速さが、前後の回の平均よりどれだけ速いか・遅いかです。")
        }
        Paper(
            claim = "慣れていない人では、筋トレのあと最大48時間、走りの負担が増えた",
            source = "Doma ほか 2019（男性10人の実験）",
            url = "https://pubmed.ncbi.nlm.nih.gov/31165339/",
        )
    }
}

@Composable
private fun NextExperimentCard() {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("次の実験", style = MaterialTheme.typography.labelLarge, color = EspressoColors.SandGold)
            Text(
                "脚トレの翌日と、3日以上空けた日に、同じコースを同じきつさで走る",
                style = MaterialTheme.typography.titleSmall,
            )
        }
    }
}

@Composable
private fun LabCard(
    title: String,
    status: String? = null,
    highlight: Boolean = false,
    content: @Composable ColumnScope.() -> Unit,
) {
    EspressoCard(modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            status?.let {
                Text(
                    it,
                    style = MaterialTheme.typography.labelLarge,
                    color = if (highlight) EspressoColors.SandGold else EspressoColors.StoneMutedText,
                )
            }
            content()
        }
    }
}

@Composable
private fun GroupRow(group: InsightGroup) {
    Row(modifier = Modifier.fillMaxWidth()) {
        Text(
            "${group.label}（${group.count}回）",
            style = MaterialTheme.typography.bodyMedium,
            modifier = Modifier.weight(1f),
        )
        group.meanPct?.let {
            Text("${formatDelta(it)}%", style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Bold)
        }
    }
}

@Composable
private fun Paper(claim: String, source: String, url: String) {
    val uriHandler = LocalUriHandler.current
    Muted("論文では: $claim")
    TextButton(
        onClick = { runCatching { uriHandler.openUri(url) } },
        contentPadding = PaddingValues(0.dp),
    ) {
        Text(source, style = MaterialTheme.typography.labelMedium)
    }
}

@Composable
private fun Muted(text: String) {
    Text(text, style = MaterialTheme.typography.bodySmall, color = EspressoColors.StoneMutedText)
}
