package com.hinata.fitlog.ui.home

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.hinata.fitlog.data.entity.WeightEntity
import com.hinata.fitlog.domain.TrendPeriod
import com.hinata.fitlog.domain.WeightTrend
import com.hinata.fitlog.domain.formatAmount
import com.hinata.fitlog.domain.formatShortDate
import com.hinata.fitlog.domain.formatTrend
import com.hinata.fitlog.domain.weightAxisOf
import com.hinata.fitlog.ui.theme.EspressoCard
import com.hinata.fitlog.ui.theme.EspressoColors
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * 体重推移（FR-07）。カード内の左に数値サマリー、右に折れ線グラフを並べる。
 *
 * 記録が0件・1件でも落ちないように、描画は2件以上のときだけ行う。
 */
@Composable
fun WeightChart(
    trend: WeightTrend,
    goal: Double?,
    period: TrendPeriod,
    onPeriodChange: (TrendPeriod) -> Unit,
    modifier: Modifier = Modifier,
    onGoalClick: (() -> Unit)? = null,
) {
    val points = trend.points

    EspressoCard(modifier = modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(
                "体重の推移",
                style = MaterialTheme.typography.titleMedium,
                color = EspressoColors.CreamText,
            )

            PeriodSelector(
                selected = period,
                onSelect = onPeriodChange,
                modifier = Modifier.padding(top = 10.dp),
            )

            Row(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    SummaryBlock(
                        label = "目標体重",
                        value = goal?.let { "${formatAmount(it)} kg" } ?: "未設定",
                        onClick = onGoalClick,
                    )
                    SummaryBlock(
                        // いつ時点の体重かが分からないと判断できないため日付を添える
                        label = points.lastOrNull()
                            ?.let { "現在(${formatShortDate(it.date)})" } ?: "現在",
                        value = points.lastOrNull()
                            ?.let { "${formatAmount(it.weight)} kg" } ?: "未記録",
                    )
                    SummaryBlock(
                        label = "期間の増減",
                        // 2件未満では増減が定義できない
                        value = trend.delta?.let { "${formatTrend(it)} kg" } ?: "—",
                        valueColor = trend.delta?.let { deltaColor(it) },
                    )
                    SummaryBlock(
                        label = "週あたり(直近4週)",
                        // 記録した日が少ないうちは出さない（weeklyWeightPace）
                        value = trend.weeklyPace?.let { "${formatTrend(it)} kg" } ?: "—",
                        valueColor = trend.weeklyPace?.let { deltaColor(it) },
                    )
                }

                Box(modifier = Modifier.weight(2f)) {
                    when {
                        points.isEmpty() -> ChartMessage("記録するとグラフが出ます")
                        // 1件では線が引けない。2件目からグラフになることを伝える
                        points.size == 1 -> ChartMessage("2件目からグラフが出ます")
                        else -> WeightLineChart(points = points, averages = trend.averages, goal = goal)
                    }
                }
            }
        }
    }
}

/**
 * 表示期間の切り替え（1ヶ月/3ヶ月/半年/1年/全期間）。選択中の1つだけがオンになる。
 */
@Composable
private fun PeriodSelector(
    selected: TrendPeriod,
    onSelect: (TrendPeriod) -> Unit,
    modifier: Modifier = Modifier,
) {
    val periods = TrendPeriod.entries
    val selectedIndex = periods.indexOf(selected)
    val shape = RoundedCornerShape(percent = 50)

    BoxWithConstraints(
        modifier = modifier
            .fillMaxWidth()
            .height(38.dp)
            .clip(shape)
            .background(EspressoColors.NestedSurface)
            .border(1.dp, EspressoColors.Border, shape)
            .padding(3.dp),
    ) {
        val segmentWidth = maxWidth / periods.size
        val indicatorOffset by animateDpAsState(
            targetValue = segmentWidth * selectedIndex,
            label = "periodIndicatorOffset",
        )

        Box(
            modifier = Modifier
                .offset(x = indicatorOffset)
                .width(segmentWidth)
                .fillMaxHeight()
                .clip(shape)
                .background(EspressoColors.SandGold),
        )

        Row(modifier = Modifier.fillMaxWidth()) {
            periods.forEach { period ->
                val isSelected = period == selected
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(period) },
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        period.label,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                        color = if (isSelected) {
                            EspressoColors.OnSandGold
                        } else {
                            EspressoColors.StoneMutedText
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

/** 減量を目指す前提なので、減少をセージオリーブ・増加をミュートコーラルで色分けする */
@Composable
private fun deltaColor(delta: Double): Color =
    if (delta > 0) EspressoColors.MutedCoral else EspressoColors.SageOliveSoftText

@Composable
private fun SummaryBlock(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    valueColor: Color? = null,
    onClick: (() -> Unit)? = null,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelMedium,
                color = EspressoColors.StoneMutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // 押せる項目だと分かるように鉛筆を添える
            if (onClick != null) {
                Icon(
                    Icons.Filled.Edit,
                    contentDescription = "目標体重を設定",
                    tint = EspressoColors.SandGold,
                    modifier = Modifier
                        .padding(start = 4.dp)
                        .size(14.dp),
                )
            }
        }
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = valueColor ?: EspressoColors.CreamText,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** 折れ線部分の高さ（横軸の日付は含まない） */
private val ChartHeight = 140.dp

/** 一番上・一番下の罫線と枠の間の余白 */
private val ChartPadY = 10.dp

/** 縦軸の数値と、罫線の左端との間隔 */
private val AxisLabelGap = 6.dp

/** 2件以上のときだけ呼ばれる折れ線グラフ本体 */
@Composable
private fun WeightLineChart(points: List<WeightEntity>, averages: List<Double>, goal: Double?) {
    val lineColor = EspressoColors.ChartLine
    val averageColor = EspressoColors.ChartAverageLine
    val goalColor = EspressoColors.ChartGoalLine
    val axisTextColor = EspressoColors.ChartAxisText
    val gridColor = EspressoColors.ChartGridLine
    val cardColor = EspressoColors.Surface

    // 目標線が枠の外に出ると見えないので、縦軸の範囲に目標体重も含める
    val values = points.map { it.weight } + listOfNotNull(goal)
    val axis = weightAxisOf(values.min(), values.max())
    val axisRange = axis.max - axis.min

    val textMeasurer = rememberTextMeasurer()
    val labelStyle = MaterialTheme.typography.labelSmall.copy(color = axisTextColor)
    val labelLayouts = remember(axis, labelStyle) {
        axis.labels.map { v -> v to textMeasurer.measure(formatAmount(v), labelStyle) }
    }
    val gutterWidth = with(LocalDensity.current) {
        (labelLayouts.maxOfOrNull { it.second.size.width } ?: 0).toDp()
    } + AxisLabelGap

    val axisTicks = axisTickIndices(points.size)

    Column(modifier = Modifier.fillMaxWidth()) {
        Canvas(
            modifier = Modifier
                .fillMaxWidth()
                .height(ChartHeight),
        ) {
            val plotLeft = gutterWidth.toPx()
            val padY = ChartPadY.toPx()
            val padX = 6f
            val usableH = size.height - padY * 2
            val usableW = size.width - plotLeft - padX * 2

            fun yOf(weight: Double): Float {
                val ratio = if (axisRange > 0) ((weight - axis.min) / axisRange).toFloat() else 0.5f
                return padY + usableH * (1f - ratio)
            }

            fun offsetAt(index: Int): Offset = Offset(
                plotLeft + padX + usableW * index / (points.size - 1),
                yOf(points[index].weight),
            )

            // 横罫線（整数kg）
            axis.lines.forEach { v ->
                val y = yOf(v)
                drawLine(gridColor, Offset(plotLeft, y), Offset(size.width, y), strokeWidth = 1f)
            }

            // 縦軸の数値
            labelLayouts.forEach { (v, layout) ->
                drawText(
                    layout,
                    topLeft = Offset(
                        plotLeft - AxisLabelGap.toPx() - layout.size.width,
                        yOf(v) - layout.size.height / 2f,
                    ),
                )
            }

            goal?.let {
                drawLine(
                    goalColor,
                    Offset(plotLeft, yOf(it)),
                    Offset(size.width, yOf(it)),
                    strokeWidth = 1.8f,
                    pathEffect = PathEffect.dashPathEffect(floatArrayOf(8f, 8f)),
                )
            }

            val linePath = Path().apply {
                val start = offsetAt(0)
                moveTo(start.x, start.y)
                for (i in 1 until points.size) {
                    val o = offsetAt(i)
                    lineTo(o.x, o.y)
                }
            }

            // 折れ線の下に淡いサンドゴールドのフェードを敷く
            val fillPath = Path().apply {
                addPath(linePath)
                val last = offsetAt(points.lastIndex)
                val first = offsetAt(0)
                lineTo(last.x, size.height - padY)
                lineTo(first.x, size.height - padY)
                close()
            }
            drawPath(
                path = fillPath,
                brush = Brush.verticalGradient(
                    colors = listOf(
                        lineColor.copy(alpha = 0.22f),
                        Color.Transparent,
                    ),
                    startY = padY,
                    endY = size.height - padY,
                ),
            )

            drawPath(
                path = linePath,
                color = lineColor,
                style = Stroke(
                    width = 1.6f,
                    cap = StrokeCap.Round,
                    join = StrokeJoin.Round,
                ),
            )

            if (points.size <= 20) {
                val dotRadius = if (points.size > 10) 2.5f else 4.2f
                for (i in points.indices) {
                    val center = offsetAt(i)
                    drawCircle(cardColor, radius = dotRadius + 2f, center = center)
                    drawCircle(lineColor, radius = dotRadius, center = center)
                }
            }

            // 7日平均。日々の上下をならした線なので、記録の線より太くして手前に描く
            if (averages.size == points.size) {
                val averagePath = Path().apply {
                    averages.forEachIndexed { i, value ->
                        val x = offsetAt(i).x
                        if (i == 0) moveTo(x, yOf(value)) else lineTo(x, yOf(value))
                    }
                }
                drawPath(
                    path = averagePath,
                    color = averageColor,
                    style = Stroke(width = 5f, cap = StrokeCap.Round, join = StrokeJoin.Round),
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = gutterWidth, top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            axisTicks.forEach { i -> ChartAxisLabel(axisDateLabel(points, i), color = axisTextColor) }
        }

        Row(
            modifier = Modifier.padding(start = gutterWidth, top = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            ChartAxisLabel("太い線: 7日平均", color = averageColor)
            ChartAxisLabel("細い線: 記録", color = lineColor)
        }
    }
}

private fun axisTickIndices(size: Int): List<Int> {
    if (size <= 1) return listOf(0).filter { it < size }
    val count = minOf(5, size)
    val lastIndex = size - 1
    return (0 until count)
        .map { step -> (step * lastIndex.toDouble() / (count - 1)).roundToInt() }
        .distinct()
}

private fun axisDateLabel(points: List<WeightEntity>, index: Int): String {
    val spanDays = ChronoUnit.DAYS.between(
        LocalDate.parse(points.first().date),
        LocalDate.parse(points.last().date),
    )
    val date = LocalDate.parse(points[index].date)
    return if (spanDays <= 120) {
        "${date.monthValue}/${date.dayOfMonth}"
    } else {
        "${date.year}/${date.monthValue}"
    }
}

@Composable
private fun ChartAxisLabel(text: String, color: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
    )
}

@Composable
private fun ChartMessage(message: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(140.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            message,
            style = MaterialTheme.typography.bodySmall,
            color = EspressoColors.StoneMutedText,
        )
    }
}
