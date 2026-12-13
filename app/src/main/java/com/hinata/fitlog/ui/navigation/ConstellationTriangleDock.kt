package com.hinata.fitlog.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.hinata.fitlog.ui.theme.WhimsicalColors
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

/**
 * コンテンツ下部が三角ドックに隠れないように確保する安全余白の高さ。
 * [com.hinata.fitlog.ui.FitLogAppRoot] から Scaffold / NavHost 経由で渡される。
 */
val ConstellationDockHeight: Dp = 104.dp

/**
 * 正規化された三角ノードの配置座標。
 * @param xFraction 画面幅に対する横位置 (0..1)
 * @param yFraction ドック高さに対する縦位置 (0..1)
 */
internal data class DockNodePosition(
    val xFraction: Float,
    val yFraction: Float,
)

/**
 * 表示する画面数（2〜7個など任意の数）から、三角ノードの安全な星座アーチ座標を自動計算する。
 *
 * タブ設定（TabVisibilityStore）での ON/OFF や将来の画面追加でも
 * 座標ハードコードによる重なりや画面外はみ出しを起こさないための純粋関数。
 */
internal fun computeDockNodePositions(count: Int): List<DockNodePosition> {
    if (count <= 0) return emptyList()
    if (count == 1) return listOf(DockNodePosition(0.5f, 0.52f))

    // ノードが多いほど左右の余白を締めて均等に収めつつ、端のボタンが切れない下限を保つ
    val horizontalMargin = when {
        count >= 7 -> 0.085f
        count >= 5 -> 0.11f
        count >= 4 -> 0.14f
        else -> 0.20f
    }
    val span = 1f - horizontalMargin * 2f

    return List(count) { index ->
        val t = index.toFloat() / (count - 1).toFloat()
        val x = horizontalMargin + span * t
        // 緩やかなアーチ＋交互の微段差で、無機質な一直線ではなく星座の連なりに見せる
        val archLift = sin(t * PI).toFloat() * 0.12f
        val stagger = if (index % 2 == 0) 0.03f else -0.03f
        val y = (0.56f - archLift + stagger).coerceIn(0.34f, 0.72f)
        DockNodePosition(xFraction = x, yFraction = y)
    }
}

/**
 * 従来のタブバーに代わる、幻想的な動的三角ボタンナビゲーション。
 *
 * 各三角形は繊細な星座ラインで結ばれ、タップすると回転・発光しながら
 * 背景の幾何学ラインと連動して画面を切り替える。
 */
@Composable
fun ConstellationTriangleDock(
    destinations: List<Destination>,
    selectedDestination: Destination,
    onSelect: (Destination) -> Unit,
    modifier: Modifier = Modifier,
) {
    val positions = remember(destinations.size) { computeDockNodePositions(destinations.size) }
    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(8f, 10f), 0f) }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .background(
                Brush.verticalGradient(
                    0.0f to WhimsicalColors.DockFadeTop,
                    0.44f to WhimsicalColors.DockFadeMid,
                    1.0f to WhimsicalColors.DockFadeBottom,
                ),
            )
            .navigationBarsPadding()
            .height(ConstellationDockHeight),
    ) {
        BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
            val density = LocalDensity.current
            val widthPx = with(density) { maxWidth.toPx() }
            val heightPx = with(density) { maxHeight.toPx() }
            val compact = destinations.size >= 6
            val nodeWidth = if (compact) 52.dp else 62.dp
            val nodeHeight = 66.dp
            val nodeWidthPx = with(density) { nodeWidth.toPx() }
            val nodeHeightPx = with(density) { nodeHeight.toPx() }

            // 三角ノード同士を結ぶ星座エッジ
            Canvas(modifier = Modifier.fillMaxSize()) {
                if (positions.isEmpty()) return@Canvas
                val centers = positions.map { pos ->
                    Offset(pos.xFraction * size.width, pos.yFraction * size.height)
                }

                // 画面両端から最初・最後のノードへ延びる細いガイド線
                drawLine(
                    color = WhimsicalColors.ConstellationLineWhite.copy(alpha = 0.18f),
                    start = Offset(0f, size.height * 0.90f),
                    end = centers.first(),
                    strokeWidth = 1.4f,
                )
                drawLine(
                    color = WhimsicalColors.ConstellationLineWhite.copy(alpha = 0.18f),
                    start = centers.last(),
                    end = Offset(size.width, size.height * 0.88f),
                    strokeWidth = 1.4f,
                )

                for (i in 0 until centers.lastIndex) {
                    drawLine(
                        color = WhimsicalColors.ConstellationLineWhite.copy(alpha = 0.30f),
                        start = centers[i],
                        end = centers[i + 1],
                        strokeWidth = 1.8f,
                        pathEffect = if (i % 2 == 1) dashEffect else null,
                    )
                }
            }

            // 動的な三角ボタン本体
            destinations.forEachIndexed { index, dest ->
                val pos = positions[index]
                val isSelected = dest == selectedDestination
                val centerX = pos.xFraction * widthPx
                val centerY = pos.yFraction * heightPx

                TriangleNavNode(
                    destination = dest,
                    index = index,
                    isSelected = isSelected,
                    compact = compact,
                    nodeWidth = nodeWidth,
                    nodeHeight = nodeHeight,
                    onClick = { onSelect(dest) },
                    modifier = Modifier.offset {
                        IntOffset(
                            x = (centerX - nodeWidthPx / 2f).roundToInt(),
                            y = (centerY - nodeHeightPx / 2f).roundToInt(),
                        )
                    },
                )
            }
        }
    }
}

@Composable
private fun TriangleNavNode(
    destination: Destination,
    index: Int,
    isSelected: Boolean,
    compact: Boolean,
    nodeWidth: Dp,
    nodeHeight: Dp,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    // 選択時は上向き(0度)へスッと回転して立ち上がり、非選択時は交互反転で幾何学リズムを作る
    val targetRotation = if (isSelected) 0f else if (index % 2 == 0) 180f else 0f
    val rotation by animateFloatAsState(
        targetValue = targetRotation,
        animationSpec = tween(durationMillis = 520, easing = FastOutSlowInEasing),
        label = "triRotation_${destination.route}",
    )
    val scale by animateFloatAsState(
        targetValue = if (isSelected) 1.12f else 1.0f,
        animationSpec = spring(dampingRatio = 0.62f, stiffness = 320f),
        label = "triScale_${destination.route}",
    )
    val liftY by animateFloatAsState(
        targetValue = if (isSelected) -6f else 0f,
        animationSpec = spring(dampingRatio = 0.68f, stiffness = 300f),
        label = "triLift_${destination.route}",
    )
    val fillColor by animateColorAsState(
        targetValue = if (isSelected) WhimsicalColors.TriangleFillActive else WhimsicalColors.TriangleFillIdle,
        animationSpec = tween(320),
        label = "triFill_${destination.route}",
    )
    val strokeColor by animateColorAsState(
        targetValue = if (isSelected) WhimsicalColors.TriangleStrokeActive else WhimsicalColors.TriangleStrokeIdle,
        animationSpec = tween(320),
        label = "triStroke_${destination.route}",
    )
    val iconTint by animateColorAsState(
        targetValue = if (isSelected) WhimsicalColors.MoonlightGold else WhimsicalColors.StarlightText.copy(alpha = 0.78f),
        animationSpec = tween(260),
        label = "triIcon_${destination.route}",
    )

    val triangleSize = if (compact) 38.dp else 44.dp
    val iconSize = if (compact) 15.dp else 17.dp
    val interactionSource = remember { MutableInteractionSource() }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .width(nodeWidth)
            .height(nodeHeight)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
                translationY = liftY.dp.toPx()
            }
            .semantics {
                selected = isSelected
                contentDescription = destination.label
            }
            .clickable(
                interactionSource = interactionSource,
                indication = null,
                role = Role.Tab,
                onClick = onClick,
            ),
    ) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(triangleSize),
        ) {
            Canvas(
                modifier = Modifier
                    .fillMaxSize()
                    .graphicsLayer { rotationZ = rotation },
            ) {
                // 選択時の淡い星光オーラ
                if (isSelected) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(
                                WhimsicalColors.AlpenglowRose.copy(alpha = 0.34f),
                                Color.Transparent,
                            ),
                            radius = size.minDimension * 0.72f,
                        ),
                    )
                }

                val outer = trianglePath(size.width, size.height, inset = 2.dp.toPx())
                drawPath(path = outer, color = fillColor)
                drawPath(
                    path = outer,
                    color = strokeColor,
                    style = Stroke(width = if (isSelected) 2.6f else 1.8f),
                )

                if (isSelected) {
                    val inner = trianglePath(size.width, size.height, inset = 7.dp.toPx())
                    drawPath(
                        path = inner,
                        color = WhimsicalColors.TriangleInnerStrokeActive,
                        style = Stroke(width = 1.4f),
                    )
                }
            }

            Icon(
                imageVector = destination.icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier
                    .padding(top = if (isSelected || index % 2 == 1) 4.dp else 0.dp)
                    .size(iconSize),
            )
        }

        Text(
            text = destination.label,
            style = TextStyle(
                fontSize = if (compact) 9.sp else 10.sp,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Medium,
                color = if (isSelected) {
                    WhimsicalColors.StatusNormalFg
                } else {
                    WhimsicalColors.StarlightText.copy(alpha = 0.76f)
                },
                shadow = Shadow(
                    color = WhimsicalColors.StarlightShadow,
                    offset = Offset(0f, 1.5f),
                    blurRadius = 5f,
                ),
            ),
            maxLines = 1,
            overflow = TextOverflow.Clip,
            modifier = Modifier.padding(top = 2.dp),
        )
    }
}

private fun trianglePath(width: Float, height: Float, inset: Float): Path = Path().apply {
    moveTo(width / 2f, inset)
    lineTo(width - inset, height - inset)
    lineTo(inset, height - inset)
    close()
}
