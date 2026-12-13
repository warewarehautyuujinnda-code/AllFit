package com.hinata.fitlog.ui.theme

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * 背景の雪山写真と幾何学ラインの上でも常に読みやすい半透明ダークガラスカード。
 *
 * 今後の画面改修で新しいカードを追加する際もこのコンポーネントを使えば、
 * 透過度・枠線・角丸の統一感が保たれ、背景写真の明暗で文字が埋もれない。
 */
@Composable
fun WhimsicalGlassCard(
    modifier: Modifier = Modifier,
    highlighted: Boolean = false,
    shape: Shape = RoundedCornerShape(20.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Card(
        modifier = modifier,
        shape = shape,
        colors = CardDefaults.cardColors(
            containerColor = if (highlighted) {
                WhimsicalColors.GlassSurfaceStrong
            } else {
                WhimsicalColors.GlassSurface
            },
            contentColor = WhimsicalColors.StarlightText,
        ),
        border = BorderStroke(
            width = 1.dp,
            color = if (highlighted) {
                WhimsicalColors.GlassBorderAccent
            } else {
                WhimsicalColors.GlassBorder
            },
        ),
        content = content,
    )
}

/**
 * [WhimsicalGlassCard] の中に入れる入れ子パネル。
 * 情報ブロックを柔らかく区切りつつ、背景の奥行きを損なわない。
 */
@Composable
fun WhimsicalNestedPanel(
    modifier: Modifier = Modifier,
    shape: Shape = RoundedCornerShape(14.dp),
    content: @Composable ColumnScope.() -> Unit,
) {
    Surface(
        modifier = modifier,
        shape = shape,
        color = WhimsicalColors.GlassNested,
        contentColor = WhimsicalColors.StarlightText,
        border = BorderStroke(1.dp, WhimsicalColors.Hairline),
    ) {
        Column(content = content)
    }
}

/**
 * 各画面の上部に置くスカイヘッダー。
 * 上部にほどよい余白を取り、背景の三日月と雪山の稜線が覗くようにする。
 * 影付きの文字スタイルにより、背景の明るい部分の上でも視認性を確保する。
 */
@Composable
fun WhimsicalScreenHeader(
    title: String,
    modifier: Modifier = Modifier,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit = {},
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(top = 8.dp, bottom = 6.dp),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium.copy(
                        letterSpacing = 1.2.sp,
                        shadow = Shadow(
                            color = WhimsicalColors.StarlightShadow,
                            offset = Offset(0f, 2f),
                            blurRadius = 6f,
                        ),
                    ),
                    color = WhimsicalColors.MoonlightGold,
                )
            }
            Text(
                text = title,
                style = MaterialTheme.typography.headlineMedium.copy(
                    fontWeight = FontWeight.ExtraBold,
                    shadow = Shadow(
                        color = WhimsicalColors.StarlightShadow,
                        offset = Offset(0f, 3f),
                        blurRadius = 10f,
                    ),
                ),
                color = WhimsicalColors.StarlightText,
            )
        }
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            content = actions,
        )
    }
}

/**
 * ローズピンク → ピーチ → 月明かりゴールドの朝焼けグラデーション進捗バー。
 */
@Composable
fun WhimsicalProgressBar(
    progress: Float,
    modifier: Modifier = Modifier,
    height: Dp = 5.dp,
) {
    val clamped = progress.coerceIn(0f, 1f)
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(height)
            .clip(RoundedCornerShape(percent = 50))
            .background(WhimsicalColors.ProgressTrack),
    ) {
        if (clamped > 0f) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(clamped)
                    .fillMaxHeight()
                    .clip(RoundedCornerShape(percent = 50))
                    .background(
                        Brush.horizontalGradient(
                            colors = listOf(
                                WhimsicalColors.AlpenglowRose,
                                WhimsicalColors.SunsetPeach,
                                WhimsicalColors.MoonlightGold,
                            ),
                        ),
                    ),
            )
        }
    }
}
