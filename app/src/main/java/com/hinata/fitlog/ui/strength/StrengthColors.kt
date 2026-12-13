package com.hinata.fitlog.ui.strength

import androidx.compose.ui.graphics.Color
import com.hinata.fitlog.domain.BodyPart
import com.hinata.fitlog.ui.theme.EspressoColors

/**
 * 部位の色。カレンダーのバッジ・タブ・種目カードの丸で共通に使う。
 * 色の実体は [EspressoColors] に集約し、テーマとの一貫性を保つ。
 */
fun bodyPartColor(part: BodyPart?): Color = EspressoColors.bodyPart(part)

/** よくやる種目タブの星 */
val FavoriteColor: Color = EspressoColors.FavoriteStar

/** 土曜・日曜と、選択中の日付セルの背景・枠 */
val SaturdayColor: Color = EspressoColors.Saturday
val SundayColor: Color = EspressoColors.Sunday
val SelectedDayBackground: Color = EspressoColors.SelectedDayFill
val SelectedDayBorder: Color = EspressoColors.SelectedDayBorder
