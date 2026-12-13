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

private val WarmEspressoColorScheme = darkColorScheme(
    primary = EspressoColors.SandGold,
    onPrimary = EspressoColors.OnSandGold,
    primaryContainer = EspressoColors.SandGoldSoft,
    onPrimaryContainer = EspressoColors.SandGoldSoftText,
    secondary = EspressoColors.SageOlive,
    onSecondary = EspressoColors.OnSandGold,
    secondaryContainer = EspressoColors.SageOliveSoft,
    onSecondaryContainer = EspressoColors.SageOliveSoftText,
    tertiary = EspressoColors.SandGoldSoftText,
    onTertiary = EspressoColors.OnSandGold,
    background = EspressoColors.Background,
    onBackground = EspressoColors.CreamText,
    surface = EspressoColors.Surface,
    onSurface = EspressoColors.CreamText,
    surfaceVariant = EspressoColors.Surface,
    onSurfaceVariant = EspressoColors.StoneMutedText,
    surfaceContainerLowest = EspressoColors.Background,
    surfaceContainerLow = EspressoColors.NestedSurface,
    surfaceContainer = EspressoColors.Surface,
    surfaceContainerHigh = EspressoColors.ElevatedSurface,
    surfaceContainerHighest = EspressoColors.ElevatedSurface,
    outline = EspressoColors.Border,
    outlineVariant = EspressoColors.Hairline,
    error = EspressoColors.MutedCoral,
    onError = EspressoColors.OnMutedCoral,
)

private val EspressoShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(24.dp),
)

private val EspressoTypography = Typography(
    displayMedium = TextStyle(
        fontSize = 38.sp,
        lineHeight = 44.sp,
        fontWeight = FontWeight.Bold,
        fontFeatureSettings = "tnum",
    ),
    headlineMedium = TextStyle(
        fontSize = 25.sp,
        lineHeight = 31.sp,
        fontWeight = FontWeight.ExtraBold,
        letterSpacing = (-0.3).sp,
    ),
    titleLarge = TextStyle(
        fontSize = 20.sp,
        lineHeight = 26.sp,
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
        fontWeight = FontWeight.SemiBold,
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
        fontWeight = FontWeight.SemiBold,
    ),
    labelMedium = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        fontWeight = FontWeight.Medium,
    ),
    labelSmall = TextStyle(
        fontSize = 10.sp,
        lineHeight = 13.sp,
        fontWeight = FontWeight.Medium,
    ),
)

/**
 * FitLog 全体のテーマ（Warm Espresso 大人ミニマル・ダーク）。
 * 端末の壁紙連動カラーで色調が崩れないよう固定のブランドカラーを採用する。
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
            insetsController.isAppearanceLightStatusBars = false
            insetsController.isAppearanceLightNavigationBars = false
        }
    }

    MaterialTheme(
        colorScheme = WarmEspressoColorScheme,
        shapes = EspressoShapes,
        typography = EspressoTypography,
        content = content,
    )
}
