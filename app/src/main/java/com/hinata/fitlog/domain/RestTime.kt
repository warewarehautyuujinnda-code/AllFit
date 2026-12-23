package com.hinata.fitlog.domain

/** 休憩時間の選択肢（秒） */
val REST_SECONDS = listOf(60, 90, 120, 180)

/** 残り秒数。切り上げるので、0 になるのは本当に終わったとき */
fun restRemainingSec(endsAtMs: Long, nowMs: Long): Int = ((endsAtMs - nowMs).coerceAtLeast(0L) + 999L).div(1000L).toInt()

fun formatRest(seconds: Int): String = "%d:%02d".format(seconds / 60, seconds % 60)
