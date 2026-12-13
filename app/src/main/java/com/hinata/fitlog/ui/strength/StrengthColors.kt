package com.hinata.fitlog.ui.strength

import androidx.compose.ui.graphics.Color
import com.hinata.fitlog.domain.BodyPart
import com.hinata.fitlog.ui.theme.WhimsicalColors

/**
 * 部位の色。カレンダーのバッジ・タブ・種目カードの丸で共通に使う。
 * 色の実体は [WhimsicalColors] に集約し、テーマとの一貫性を保つ。
 */
fun bodyPartColor(part: BodyPart?): Color = WhimsicalColors.bodyPart(part)

/** よくやる種目タブの星 */
val FavoriteColor: Color = WhimsicalColors.FavoriteStar

/** 土曜・日曜と、選択中の日付セルの背景・枠 */
val SaturdayColor: Color = WhimsicalColors.Saturday
val SundayColor: Color = WhimsicalColors.Sunday
val SelectedDayBackground: Color = WhimsicalColors.SelectedDayFill
val SelectedDayBorder: Color = WhimsicalColors.SelectedDayBorder
