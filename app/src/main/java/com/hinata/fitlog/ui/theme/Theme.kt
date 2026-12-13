package com.hinata.fitlog.ui.theme

import android.app.Activity
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat

private val WhimsicalDarkColors = darkColorScheme(
    primary = WhimsicalColors.AlpenglowRose,
    onPrimary = WhimsicalColors.OnAccentDark,
    primaryContainer = WhimsicalColors.StatusNormalBg,
    onPrimaryContainer = WhimsicalColors.StatusNormalFg,
    secondary = WhimsicalColors.SunsetPeach,
    onSecondary = WhimsicalColors.OnAccentDark,
    secondaryContainer = WhimsicalColors.NightSkyElevated,
    onSecondaryContainer = WhimsicalColors.StarlightText,
    tertiary = WhimsicalColors.MoonlightGold,
    onTertiary = WhimsicalColors.OnAccentDark,
    background = WhimsicalColors.NightSkyDeep,
    onBackground = WhimsicalColors.StarlightText,
    surface = WhimsicalColors.NightSkySurface,
    onSurface = WhimsicalColors.StarlightText,
    surfaceVariant = WhimsicalColors.GlassSurface,
    onSurfaceVariant = WhimsicalColors.DuskMutedText,
    surfaceContainerLowest = WhimsicalColors.NightSkyDeep,
    surfaceContainerLow = WhimsicalColors.GlassNested,
    surfaceContainer = WhimsicalColors.GlassSurface,
    surfaceContainerHigh = WhimsicalColors.GlassSurfaceStrong,
    surfaceContainerHighest = WhimsicalColors.NightSkyElevated,
    outline = WhimsicalColors.GlassBorder,
    outlineVariant = WhimsicalColors.Hairline,
    error = WhimsicalColors.CoralError,
    onError = WhimsicalColors.OnCoralError,
)

private val WhimsicalShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(26.dp),
)

private val WhimsicalTypography = Typography(
    displayMedium = TextStyle(
        fontSize = 38.sp,
        lineHeight = 44.sp,
        fontWeight = FontWeight.ExtraBold,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 26.sp,
        lineHeight = 32.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = 0.4.sp,
    ),
    titleLarge = TextStyle(
        fontSize = 21.sp,
        lineHeight = 27.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 22.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    ),
    titleSmall = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Bold,
    ),
    bodyLarge = TextStyle(
        fontSize = 15.sp,
        lineHeight = 22.sp,
        fontFeatureSettings = "tnum",
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontFeatureSettings = "tnum",
    ),
    bodySmall = TextStyle(
        fontSize = 12.sp,
        lineHeight = 17.sp,
        fontFeatureSettings = "tnum",
    ),
    labelLarge = TextStyle(
        fontSize = 13.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Bold,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.SemiBold,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Medium,
    ),
)

/**
 * FitLog 全体のテーマ。
 * 雪山と星空の背景に調和する Whimsical Constellation ダークパレットを既定とし、
 * 端末の壁紙連動カラーで色味が崩れないように固定ブランドカラーを採用する。
 */
@Composable
fun FitLogTheme(
    darkTheme: Boolean = true,
    dynamicColor: Boolean = false,
    content: @Composable () -> Unit,
) {
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val insetsController = WindowCompat.getInsetsController(window, view)
            // 暗い夜空背景の上でステータスバー・ナビゲーションバーのアイコンを白く保つ
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = WhimsicalDarkColors,
        shapes = WhimsicalShapes,
        typography = WhimsicalTypography,
        content = content,
    )
}
