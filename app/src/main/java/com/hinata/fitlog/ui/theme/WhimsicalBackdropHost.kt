package com.hinata.fitlog.ui.theme

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import com.hinata.fitlog.R
import com.hinata.fitlog.ui.navigation.Destination
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin

/**
 * アプリ全体の背景外殻（雪山＆星空写真 + 読みやすさ用ベール + 動的幾何学星座ライン）。
 *
 * 各画面（HomeScreen / StrengthScreen など）と背景・アニメーションを完全に分離することで、
 * 今後の機能改修時に個別の画面から背景演出を壊さない構造を保つ。
 * 幾何学ライン層は純描画の Canvas であり、タッチ操作を奪わない。
 */
@Composable
fun WhimsicalBackdropHost(
    activeDestination: Destination,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit,
) {
    val moodTint by animateColorAsState(
        targetValue = WhimsicalColors.moodTintFor(activeDestination),
        animationSpec = tween(durationMillis = 750, easing = FastOutSlowInEasing),
        label = "backdropMoodTint",
    )

    // 画面切替ごとに雪山背景がわずかにパララックス移動・ズームし、空間が移ろう感覚を演出する
    val parallax = remember(activeDestination) { backdropParallaxOf(activeDestination) }
    val scale by animateFloatAsState(
        targetValue = parallax.scale,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "backdropScale",
    )
    val shiftX by animateFloatAsState(
        targetValue = parallax.shiftXFraction,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "backdropShiftX",
    )
    val shiftY by animateFloatAsState(
        targetValue = parallax.shiftYFraction,
        animationSpec = tween(durationMillis = 850, easing = FastOutSlowInEasing),
        label = "backdropShiftY",
    )

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(WhimsicalColors.NightSkyDeep),
    ) {
        // Layer 1: 雪山＆星空の背景画像（文字なし）
        Image(
            painter = painterResource(id = R.drawable.bg_twilight_mountain),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                    translationX = size.width * shiftX
                    translationY = size.height * shiftY
                },
        )

        // Layer 2: 上部は雪山を活かしつつ、下部の文字可読性を担保するナイトベール＋画面別ティント
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.verticalGradient(
                        0.0f to WhimsicalColors.VeilTop,
                        0.42f to WhimsicalColors.VeilMiddle,
                        1.0f to WhimsicalColors.VeilBottom,
                    ),
                ),
        )
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(
                    Brush.radialGradient(
                        colors = listOf(moodTint, Color.Transparent),
                        radius = 1200f,
                    ),
                ),
        )

        // Layer 3: 画面切替に連動して奇妙に組み替わる幾何学・星座ライン（タッチ透過）
        ConstellationGeometryOverlay(
            formationSeed = activeDestination.ordinal + 1,
            modifier = Modifier.fillMaxSize(),
        )

        // Layer 4: 各画面のコンテンツと三角ナビゲーション
        content()
    }
}

private data class BackdropParallax(
    val scale: Float,
    val shiftXFraction: Float,
    val shiftYFraction: Float,
)

private fun backdropParallaxOf(destination: Destination): BackdropParallax = when (destination) {
    Destination.HOME -> BackdropParallax(scale = 1.05f, shiftXFraction = 0.0f, shiftYFraction = 0.0f)
    Destination.WEIGHT -> BackdropParallax(scale = 1.08f, shiftXFraction = 0.018f, shiftYFraction = -0.008f)
    Destination.STRENGTH -> BackdropParallax(scale = 1.09f, shiftXFraction = -0.018f, shiftYFraction = -0.012f)
    Destination.RUNNING -> BackdropParallax(scale = 1.07f, shiftXFraction = 0.012f, shiftYFraction = 0.012f)
    Destination.MEAL -> BackdropParallax(scale = 1.06f, shiftXFraction = -0.012f, shiftYFraction = 0.010f)
    Destination.DATA -> BackdropParallax(scale = 1.07f, shiftXFraction = 0.015f, shiftYFraction = -0.014f)
    Destination.SETTINGS -> BackdropParallax(scale = 1.04f, shiftXFraction = -0.010f, shiftYFraction = 0.006f)
}

/**
 * 細い直線・破線・交点の角度アーク・小さな浮遊三角形・星点からなる動的幾何学レイヤー。
 *
 * 座標はすべて正規化空間 (0..1) で計算するため、端末サイズ・アスペクト比・画面回転が変わっても
 * 破綻しない。[formationSeed] が変わるたびに、頂点ごとに時間差とねじれ軌道を加えて
 * 新しい星座フォーメーションへ滑らかに再構成する。
 */
@Composable
private fun ConstellationGeometryOverlay(
    formationSeed: Int,
    modifier: Modifier = Modifier,
) {
    var fromFormation by remember { mutableStateOf(constellationFormationFor(formationSeed)) }
    var toFormation by remember { mutableStateOf(constellationFormationFor(formationSeed)) }
    val morphProgress = remember { Animatable(1f) }
    val pulse = remember { Animatable(0f) }

    LaunchedEffect(formationSeed) {
        val next = constellationFormationFor(formationSeed)
        if (next != toFormation) {
            // 連続タップされても現在の途中座標から自然につながるようにする
            val tNow = morphProgress.value
            fromFormation = interpolateFormation(fromFormation, toFormation, tNow)
            toFormation = next
            morphProgress.snapTo(0f)
            pulse.snapTo(1f)
            morphProgress.animateTo(
                targetValue = 1f,
                animationSpec = tween(durationMillis = 920, easing = LinearEasing),
            )
        }
    }

    LaunchedEffect(formationSeed) {
        if (pulse.value > 0f) {
            pulse.animateTo(
                targetValue = 0f,
                animationSpec = tween(durationMillis = 820, easing = FastOutSlowInEasing),
            )
        }
    }

    // 待機中の静かな浮遊・呼吸サイクル
    val infiniteTransition = rememberInfiniteTransition(label = "constellationBreath")
    val phase by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = (2.0 * PI).toFloat(),
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 16000, easing = LinearEasing),
            repeatMode = RepeatMode.Restart,
        ),
        label = "constellationPhase",
    )

    val dashEffect = remember { PathEffect.dashPathEffect(floatArrayOf(10f, 14f), 0f) }

    Canvas(modifier = modifier) {
        val w = size.width
        val h = size.height
        val rawT = morphProgress.value
        val pulseBoost = pulse.value

        val pts = List(CONSTELLATION_NODE_COUNT) { i ->
            val start = fromFormation[i]
            val end = toFormation[i]
            val eased = eerieBackEase(rawT, i)
            val swirl = sin(rawT * PI).toFloat() * 0.036f * if (i % 2 == 0) 1f else -1f
            val breathX = sin(phase + i * 1.35f) * 0.008f
            val breathY = cos(phase + i * 1.75f) * 0.007f
            val nx = (start.x + (end.x - start.x) * eased + swirl * cos(i.toFloat()) + breathX)
                .coerceIn(0.02f, 0.98f)
            val ny = (start.y + (end.y - start.y) * eased + swirl * sin(i.toFloat()) + breathY)
                .coerceIn(0.04f, 0.86f)
            Offset(nx * w, ny * h)
        }

        val lineBaseAlpha = (0.34f + pulseBoost * 0.28f).coerceAtMost(0.82f)

        // 1. 星座の線（実線＋破線）
        CONSTELLATION_EDGES.forEachIndexed { idx, (a, b) ->
            val isWarm = idx % 4 == 0
            val color = if (isWarm) {
                WhimsicalColors.ConstellationLineGold.copy(alpha = lineBaseAlpha * 0.95f)
            } else {
                WhimsicalColors.ConstellationLineWhite.copy(alpha = lineBaseAlpha * 0.78f)
            }
            drawLine(
                color = color,
                start = pts[a],
                end = pts[b],
                strokeWidth = if (isWarm) 2.2f else 1.7f,
                pathEffect = if (idx in CONSTELLATION_DASHED_EDGES) dashEffect else null,
            )
        }

        // 2. 交点の角度アーク（天球図・幾何学図形のアクセント）
        CONSTELLATION_ARC_CORNERS.forEach { (a, v, b) ->
            drawAngleArc(
                vertex = pts[v],
                from = pts[a],
                to = pts[b],
                radius = 24f + sin(phase * 2f + v) * 3.5f,
                color = WhimsicalColors.ConstellationArcTint.copy(alpha = lineBaseAlpha * 0.85f),
            )
        }

        // 3. 浮遊する小さな中空三角形と星点
        pts.forEachIndexed { idx, p ->
            if (idx in CONSTELLATION_MINI_TRIS) {
                val rot = phase * (if (idx % 2 == 0) 1f else -1f) + idx
                drawMiniTriangle(
                    center = Offset(p.x + 22f, p.y - 22f),
                    radius = 11f + pulseBoost * 3.5f,
                    rotationRad = rot,
                    color = WhimsicalColors.ConstellationLineGold.copy(
                        alpha = (lineBaseAlpha * 1.18f).coerceAtMost(0.95f),
                    ),
                )
            }
            val dotRadius = if (idx % 3 == 0) 4.4f else 2.8f
            val dotColor = if (idx % 3 == 0) {
                WhimsicalColors.ConstellationLineGold.copy(
                    alpha = (lineBaseAlpha * 1.4f).coerceAtMost(0.95f),
                )
            } else {
                WhimsicalColors.ConstellationLineWhite.copy(
                    alpha = (lineBaseAlpha * 1.1f).coerceAtMost(0.9f),
                )
            }
            drawCircle(color = dotColor, radius = dotRadius, center = p)
        }
    }
}

private fun DrawScope.drawAngleArc(
    vertex: Offset,
    from: Offset,
    to: Offset,
    radius: Float,
    color: Color,
) {
    val startRad = atan2(from.y - vertex.y, from.x - vertex.x)
    val endRad = atan2(to.y - vertex.y, to.x - vertex.x)
    var sweepRad = endRad - startRad
    while (sweepRad > PI) sweepRad -= (2.0 * PI).toFloat()
    while (sweepRad < -PI) sweepRad += (2.0 * PI).toFloat()

    val startDeg = (startRad * 180.0 / PI).toFloat()
    val sweepDeg = (sweepRad * 180.0 / PI).toFloat()

    drawArc(
        color = color,
        startAngle = startDeg,
        sweepAngle = sweepDeg,
        useCenter = false,
        topLeft = Offset(vertex.x - radius, vertex.y - radius),
        size = Size(radius * 2f, radius * 2f),
        style = Stroke(width = 1.6f),
    )
}

private fun DrawScope.drawMiniTriangle(
    center: Offset,
    radius: Float,
    rotationRad: Float,
    color: Color,
) {
    val path = Path()
    for (k in 0 until 3) {
        val angle = rotationRad - (PI / 2.0).toFloat() + k * (2.0 * PI / 3.0).toFloat()
        val x = center.x + cos(angle) * radius
        val y = center.y + sin(angle) * radius
        if (k == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    drawPath(path = path, color = color, style = Stroke(width = 1.8f))
}

/** 頂点ごとにわずかな時間差とオーバーシュートを付けて「奇妙に組み替わる」軌跡を作る */
private fun eerieBackEase(rawT: Float, index: Int): Float {
    val delay = (index % 5) * 0.055f
    val local = ((rawT - delay) / (1f - delay)).coerceIn(0f, 1f)
    val c1 = 1.55f
    val c3 = c1 + 1f
    val shifted = local - 1f
    return 1f + c3 * shifted.pow(3) + c1 * shifted.pow(2)
}

private fun interpolateFormation(
    from: List<NormalizedPoint>,
    to: List<NormalizedPoint>,
    rawT: Float,
): List<NormalizedPoint> = List(from.size) { i ->
    val eased = eerieBackEase(rawT, i)
    NormalizedPoint(
        x = (from[i].x + (to[i].x - from[i].x) * eased).coerceIn(0.02f, 0.98f),
        y = (from[i].y + (to[i].y - from[i].y) * eased).coerceIn(0.04f, 0.86f),
    )
}

internal data class NormalizedPoint(val x: Float, val y: Float)

private const val CONSTELLATION_NODE_COUNT = 13

private val BASE_ANCHORS = listOf(
    NormalizedPoint(0.07f, 0.08f),
    NormalizedPoint(0.29f, 0.14f),
    NormalizedPoint(0.53f, 0.09f),
    NormalizedPoint(0.78f, 0.16f),
    NormalizedPoint(0.94f, 0.11f),
    NormalizedPoint(0.38f, 0.27f),
    NormalizedPoint(0.72f, 0.30f),
    NormalizedPoint(0.90f, 0.42f),
    NormalizedPoint(0.86f, 0.62f),
    NormalizedPoint(0.62f, 0.78f),
    NormalizedPoint(0.35f, 0.81f),
    NormalizedPoint(0.13f, 0.69f),
    NormalizedPoint(0.08f, 0.40f),
)

private val CONSTELLATION_EDGES = listOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4,
    1 to 5, 2 to 5, 5 to 6, 6 to 7, 4 to 7,
    7 to 8, 8 to 9, 9 to 10, 10 to 11, 11 to 12,
    8 to 12, 5 to 9, 3 to 6, 0 to 10,
)

private val CONSTELLATION_DASHED_EDGES = setOf(4, 9, 13, 16)

private val CONSTELLATION_ARC_CORNERS = listOf(
    Triple(0, 1, 2),
    Triple(1, 2, 3),
    Triple(2, 5, 6),
    Triple(6, 7, 8),
    Triple(8, 9, 10),
    Triple(9, 10, 11),
)

private val CONSTELLATION_MINI_TRIS = setOf(1, 3, 6, 9, 11)

/**
 * seed（画面のインデックス）ごとに決定的な星座フォーメーションを返す。
 * 将来タブが増えてもハードコード追加なしで固有の配置が生成される。
 */
internal fun constellationFormationFor(seed: Int): List<NormalizedPoint> {
    var state = (seed.toLong() * 9301L + 49297L) % 2147483647L
    fun nextRand(): Float {
        state = (state * 16807L) % 2147483647L
        return (state - 1L).toFloat() / 2147483646f
    }

    return BASE_ANCHORS.map { anchor ->
        val jx = (nextRand() - 0.5f) * 0.22f
        val jy = (nextRand() - 0.5f) * 0.11f
        NormalizedPoint(
            x = (anchor.x + jx).coerceIn(0.03f, 0.97f),
            y = (anchor.y + jy).coerceIn(0.05f, 0.84f),
        )
    }
}
