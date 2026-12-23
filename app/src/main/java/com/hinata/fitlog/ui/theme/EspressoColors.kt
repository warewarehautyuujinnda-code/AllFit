package com.hinata.fitlog.ui.theme

import androidx.compose.ui.graphics.Color
import com.hinata.fitlog.domain.BodyPart

/**
 * FitLog の Warm Espresso（大人ミニマル・ダーク）カラーパレット。
 *
 * 画面ごとに色コードを直書きせず、このファイルに集約することで
 * 今後の改修や微調整でも全体の統一感と落ち着いた視認性を保ち続ける。
 */
object EspressoColors {
    // ベース背景・カード階層（黒すぎない温かみのあるチャコール）
    val Background = Color(0xFF131211)
    val Surface = Color(0xFF1D1B19)
    val NestedSurface = Color(0xFF171513)
    val ElevatedSurface = Color(0xFF262320)
    val NavBarBackground = Color(0xFF161513)

    // 極細ウォームボーダー・区切り線
    val Border = Color(0xFF2E2B27)
    val Hairline = Color(0xFF282522)

    // テキスト（目に優しいクリームホワイト＋ストーングレー）
    val CreamText = Color(0xFFF2EDE6)
    val StoneMutedText = Color(0xFF9A938A)

    // 主アクセント：シャンパン・サンドゴールド
    val SandGold = Color(0xFFD6B585)
    val OnSandGold = Color(0xFF151311)
    val SandGoldSoft = Color(0x26D6B585)
    val SandGoldSoftBorder = Color(0x59D6B585)
    val SandGoldSoftText = Color(0xFFE6CCA2)

    // 補助アクセント：落ち着いたセージオリーブ
    val SageOlive = Color(0xFF8BA87C)
    val SageOliveSoft = Color(0x298BA87C)
    val SageOliveSoftBorder = Color(0x598BA87C)
    val SageOliveSoftText = Color(0xFFB3CC9F)

    // コンディションステータス（色だけに頼らず記号・言葉と併用する）
    val StatusNormalBg = SageOliveSoft
    val StatusNormalBorder = SageOliveSoftBorder
    val StatusNormalFg = SageOliveSoftText

    val StatusEasyBg = Color(0x29E2B364)
    val StatusEasyBorder = Color(0x59E2B364)
    val StatusEasyFg = Color(0xFFF1CB87)

    val StatusRecoveryBg = Color(0x29DF6B6B)
    val StatusRecoveryBorder = Color(0x66DF6B6B)
    val StatusRecoveryFg = Color(0xFFF5A3A3)

    val StatusUnknownBg = Color(0x269A938A)
    val StatusUnknownBorder = Color(0x599A938A)
    val StatusUnknownFg = CreamText

    // エラー・削除・体重増加表示
    val MutedCoral = Color(0xFFDF6B6B)
    val OnMutedCoral = Color(0xFF1A0B0B)

    // グラフ・進捗バー
    val ProgressTrack = Color(0xFF2B2824)
    val ChartLine = SandGold
    val ChartAverageLine = CreamText
    val ChartGoalLine = Color(0x999A938A)
    val ChartGridLine = Hairline
    val ChartAxisText = StoneMutedText

    // 筋トレ部位カラー（ウォームダーク上で識別しやすく、かつ派手すぎない固定色）
    fun bodyPart(part: BodyPart?): Color = when (part) {
        BodyPart.CHEST -> Color(0xFFE05A4E)
        BodyPart.BACK -> Color(0xFF5B93E8)
        BodyPart.SHOULDER -> Color(0xFF5FB079)
        BodyPart.ARM -> Color(0xFFD973A3)
        BodyPart.ABS -> Color(0xFFB3826B)
        BodyPart.LEG -> Color(0xFFA87EE0)
        null -> StoneMutedText
    }

    val FavoriteStar = SandGold
    val Saturday = Color(0xFF7CA4E8)
    val Sunday = Color(0xFFE07A7A)
    val SelectedDayFill = SandGoldSoft
    val SelectedDayBorder = SandGold
}
