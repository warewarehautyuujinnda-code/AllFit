package com.hinata.fitlog.domain

import kotlin.math.ceil
import kotlin.math.floor

/** RPE の早見表の1マス。[short] は「あと何回できたか」 */
data class RpeGuideItem(val rpe: String, val short: String)

/** セット入力画面に出す早見表。きつい順 */
val RPE_GUIDE = listOf(
    RpeGuideItem("10", "もう無理"),
    RpeGuideItem("9", "あと1回"),
    RpeGuideItem("8", "あと2回"),
    RpeGuideItem("7", "あと3回"),
    RpeGuideItem("6", "あと4回"),
)

/** 残りの回数を言い切れる下限。余裕が大きいほど、あと何回できたかの見積もりは当てにならない */
private const val MIN_COUNTABLE_RPE = 6.0

/** 入力された RPE の意味。空欄や、保存できない値なら null */
fun rpeMeaning(text: String): String? {
    val rpe = parseOptionalRpe(text)?.value ?: return null
    if (rpe == 10.0) return "もう1回もできない"
    if (rpe < MIN_COUNTABLE_RPE) return "まだかなり余裕があった"
    val left = 10.0 - rpe
    val from = floor(left).toInt()
    val to = ceil(left).toInt()
    return if (from == to) "あと${from}回できた" else "あと${from}〜${to}回できた"
}
