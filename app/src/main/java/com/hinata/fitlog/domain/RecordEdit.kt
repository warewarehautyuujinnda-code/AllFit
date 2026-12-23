package com.hinata.fitlog.domain

import com.hinata.fitlog.data.entity.StrengthSetEntity
import java.math.BigDecimal

/** 入力欄から読み取った1セット分。未入力は null */
data class SetValues(val weight: Double?, val reps: Int?, val rpe: Double?)

/** 編集後に書き込むセットと、余って消すセットの id */
data class SetChanges(val upserts: List<StrengthSetEntity>, val removedIds: List<String>)

/**
 * 編集した内容を、元のセットに上から順に当てはめる。
 * 元の id を使い回すのは、作り直すと、編集前のバックアップを読み込んだときに
 * 前のセットが別物として足され、セットが二重になるため。
 */
fun setChangesOf(recordId: String, current: List<StrengthSetEntity>, edited: List<SetValues>): SetChanges {
    val old = current.sortedBy { it.setIndex }
    val upserts = edited.mapIndexed { index, set ->
        val base = old.getOrNull(index) ?: StrengthSetEntity(recordId = recordId, setIndex = index)
        base.copy(setIndex = index, weight = set.weight, reps = set.reps, rpe = set.rpe)
    }
    return SetChanges(upserts, old.drop(edited.size).map { it.id })
}

/** 保存済みの数値を入力欄に戻す文字列。丸めると、開いて保存しただけで値が変わるため丸めない */
fun inputTextOf(value: Double): String = BigDecimal.valueOf(value).stripTrailingZeros().toPlainString()
