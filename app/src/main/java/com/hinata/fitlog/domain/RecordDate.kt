package com.hinata.fitlog.domain

/**
 * 記録画面の日付欄が指す日。自分で選ぶまでは「今日」に追従し、選んだらその日のまま動かさない。
 *
 * 画面を開いた時点の日付を持ち続けると、アプリが裏に残ったまま日をまたいだときに、
 * 今日の記録が前の日のものとして保存されてしまう（Issue #136）。
 *
 * @param picked 自分で選んだ日（yyyy-MM-dd）。今日に追従しているあいだは null
 */
data class RecordDate(val picked: String? = null) {
    fun on(today: String): String = picked ?: today

    companion object {
        /** 今日を選んだときは固定せず、追従に戻す */
        fun pick(date: String, today: String): RecordDate = RecordDate(date.takeIf { it != today })
    }
}
