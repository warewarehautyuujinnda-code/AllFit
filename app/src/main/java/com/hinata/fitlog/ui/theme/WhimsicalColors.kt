package com.hinata.fitlog.ui.theme

import androidx.compose.ui.graphics.Color
import com.hinata.fitlog.domain.BodyPart
import com.hinata.fitlog.ui.navigation.Destination

/**
 * FitLog の Whimsical Constellation UI カラーパレット。
 *
 * 画面ごとに色コードを直書きせず、このファイルに集約することで
 * 今後の改修やテーマ調整でも全体の統一感と可読性を保ち続ける。
 */
object WhimsicalColors {
    // 夜空・雪山ベース
    val NightSkyDeep = Color(0xFF0D0F1D)
    val NightSkySurface = Color(0xFF15172B)
    val NightSkyElevated = Color(0xFF1E203A)

    // 背景写真の上で視認性を保つ半透明ダークガラス
    val GlassSurface = Color(0xBD0F1121)
    val GlassSurfaceStrong = Color(0xD6121428)
    val GlassNested = Color(0x940A0C18)
    val GlassBorder = Color(0x28FFF0F8)
    val GlassBorderAccent = Color(0x66F494AE)
    val Hairline = Color(0x1EFFFFFF)

    // 朝焼けアルペングロー＆月明かりアクセント
    val AlpenglowRose = Color(0xFFF494AE)
    val SunsetPeach = Color(0xFFFAB48E)
    val MoonlightGold = Color(0xFFF6D89E)
    val TwilightLavender = Color(0xFFC0B3ED)
    val OnAccentDark = Color(0xFF151221)

    // テキスト
    val StarlightText = Color(0xFFF8F5FB)
    val DuskMutedText = Color(0xFFB6B0CE)
    val StarlightShadow = Color(0xA6000000)

    // 背景写真の上に重ねる読みやすさ用ベール（上部は雪山を見せ、下部は文字をくっきりさせる）
    val VeilTop = Color(0x300E1020)
    val VeilMiddle = Color(0x66101122)
    val VeilBottom = Color(0xCC0B0C18)

    // 下部三角ナビゲーションドック用
    val DockFadeTop = Color(0x000A0B16)
    val DockFadeMid = Color(0xDB0A0B16)
    val DockFadeBottom = Color(0xF7090A14)
    val TriangleFillIdle = Color(0xAD0F1121)
    val TriangleFillActive = Color(0x3DF494AE)
    val TriangleStrokeIdle = Color(0x7AFFF4FA)
    val TriangleStrokeActive = MoonlightGold
    val TriangleInnerStrokeActive = Color(0xA6F494AE)
    val ConstellationLineWhite = Color(0xFFFFF8FC)
    val ConstellationLineGold = MoonlightGold
    val ConstellationArcTint = Color(0xFFFFE8F0)

    // コンディションステータス（色だけに頼らず記号・言葉と併用する）
    val StatusNormalBg = Color(0x33F494AE)
    val StatusNormalBorder = Color(0x99F494AE)
    val StatusNormalFg = Color(0xFFFFE0E9)

    val StatusEasyBg = Color(0x33F6C574)
    val StatusEasyBorder = Color(0x99F6C574)
    val StatusEasyFg = MoonlightGold

    val StatusRecoveryBg = Color(0x38F2727D)
    val StatusRecoveryBorder = Color(0xA6F2727D)
    val StatusRecoveryFg = Color(0xFFFFB8BF)

    val StatusUnknownBg = Color(0x2E9D99B8)
    val StatusUnknownBorder = Color(0x7A9D99B8)
    val StatusUnknownFg = StarlightText

    // 危険・削除・増加アラート
    val CoralError = Color(0xFFF2727D)
    val OnCoralError = Color(0xFF1F090C)

    // グラフ・進捗用
    val ProgressTrack = Color(0x24FFFFFF)
    val ChartLinePrimary = AlpenglowRose
    val ChartLineMid = SunsetPeach
    val ChartLineEnd = MoonlightGold
    val ChartGoalLine = Color(0xA6F6D89E)
    val ChartGridLine = Color(0x1EFFFFFF)
    val ChartAxisText = DuskMutedText

    // 筋トレ部位カラー（夜空ガラス上で識別しやすい固定色）
    fun bodyPart(part: BodyPart?): Color = when (part) {
        BodyPart.CHEST -> Color(0xFFEF5350)
        BodyPart.BACK -> Color(0xFF60A5FA)
        BodyPart.SHOULDER -> Color(0xFF4ADE80)
        BodyPart.ARM -> Color(0xFFF472B6)
        BodyPart.ABS -> Color(0xFFC48B73)
        BodyPart.LEG -> Color(0xFFC084FC)
        null -> Color(0xFF9E9AB8)
    }

    val FavoriteStar = MoonlightGold
    val Saturday = Color(0xFF8AB4F8)
    val Sunday = Color(0xFFF59AA8)
    val SelectedDayFill = Color(0x36F494AE)
    val SelectedDayBorder = AlpenglowRose

    /**
     * 画面ごとの淡い光のティント。三角ボタンで画面を切り替えると
     * 背景の雰囲気もほんのり変化する。
     */
    fun moodTintFor(destination: Destination): Color = when (destination) {
        Destination.HOME -> Color(0x29F494AE)
        Destination.WEIGHT -> Color(0x2B8CB9FF)
        Destination.STRENGTH -> Color(0x30C08CFF)
        Destination.RUNNING -> Color(0x30FAB48E)
        Destination.MEAL -> Color(0x2BF6D89E)
        Destination.DATA -> Color(0x2978D2DC)
        Destination.SETTINGS -> Color(0x299B94D7)
    }
}
