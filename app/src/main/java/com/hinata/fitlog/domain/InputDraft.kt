package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthSetEntity
import kotlinx.serialization.Serializable

/** 入力途中の1セット。数値になっていない文字も、打ったとおりに残す */
@Serializable
data class DraftSet(
    val weight: String = "",
    val reps: String = "",
    val rpe: String = "",
    val done: Boolean = false,
)

/** セット入力画面の、まだ保存していない内容 */
@Serializable
data class InputDraft(
    val sets: List<DraftSet>,
    val memo: String = "",
    /** 記録する日（yyyy-MM-dd）。残さないと、別の日の分として入力した続きが今日の記録になってしまう */
    val date: String? = null,
)

/** 最後に触ってからこれだけたった途中の内容は、別の日のトレーニングとみなして使わない */
private const val DRAFT_KEEP_MS = 6 * 60 * 60 * 1000L

/** 0時では区切らない。日をまたいでトレーニングしている途中で消さないため */
fun isDraftFresh(savedAtMs: Long, nowMs: Long): Boolean = nowMs - savedAtMs in 0..DRAFT_KEEP_MS

/**
 * 前回のセットの重量・回数を入力欄に入れる。RPE はその場のきつさなので入れない。
 * 完了にしたセットは今日やった実績なので、そのまま残す。
 */
fun fillFromLast(current: List<DraftSet>, last: List<StrengthSetEntity>): List<DraftSet> {
    val filled = last.sortedBy { it.setIndex }.map {
        DraftSet(weight = it.weight?.let(::inputTextOf).orEmpty(), reps = it.reps?.toString().orEmpty())
    }
    return List(maxOf(filled.size, current.indexOfLast { it.done } + 1)) { index ->
        current.getOrNull(index)?.takeIf { it.done } ?: filled.getOrNull(index) ?: DraftSet()
    }
}
