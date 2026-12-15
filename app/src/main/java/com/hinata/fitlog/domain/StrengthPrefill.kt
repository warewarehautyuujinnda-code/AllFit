package com.hinata.fitlog.domain

import com.hinata.fitlog.data.ExerciseAdvice

/**
 * ホームの「今日のおすすめ」から筋トレの記録画面を開くときに、あらかじめ入れておく1セット分。
 * 重量・回数は入力欄にそのまま入れるテキストで、おすすめから決められないものは空文字にする。
 * RPE はその場のきつさを記録するものなので、ここでは持たない（入れておくと実際とずれた記録になる）。
 */
data class PrefillSet(val weight: String, val reps: String)

/** おすすめから作るセットの行の上限。セット数の読み違いで行が並びすぎないようにする */
private const val MAX_PREFILL_SETS = 10

/** 「52.5kg」の 52.5 */
private val WEIGHT = Regex("""(\d+(?:\.\d+)?)\s*(?:kg|KG|ｋｇ)""")

/** 「6〜12回」のような回数の幅。どの回数にするかはその場で決めるものなので、入れておかない */
private val REP_RANGE = Regex("""\d+\s*[〜～~\-－]\s*\d+\s*回""")

/** 「12回」や「12/11/10回」（セットごとの回数） */
private val REPS = Regex("""(\d+(?:\s*/\s*\d+)*)\s*回""")

/**
 * ラズパイのおすすめ（例: `45kg × 12/11/10回`、3セット）から、記録画面に入れておくセットの行を作る。
 *
 * - 重量はどのセットも同じ値を入れる。「自重」など重量が書かれていなければ空にする。
 * - 回数は「12回」ならどのセットも 12、「12/11/10回」なら 1セット目から順に 12・11・10。
 *   「6〜12回」のような幅のときは空にする（決めつけない）。
 * - 行の数は、おすすめのセット数とセットごとの回数の数の多いほう（どちらも無ければ1行）。
 *   セットごとの回数が足りない行は、最後の回数を使う。
 */
fun prefillSetsOf(advice: ExerciseAdvice): List<PrefillSet> {
    val target = advice.target
    val weight = WEIGHT.find(target)?.groupValues?.get(1).orEmpty()
    val reps = if (REP_RANGE.containsMatchIn(target)) {
        emptyList()
    } else {
        REPS.find(target)?.groupValues?.get(1)?.split("/")?.map { it.trim() }.orEmpty()
    }
    val count = maxOf(advice.sets ?: 1, reps.size, 1).coerceAtMost(MAX_PREFILL_SETS)
    return List(count) { index ->
        PrefillSet(weight = weight, reps = reps.getOrElse(index) { reps.lastOrNull().orEmpty() })
    }
}

/**
 * 記録画面に目安として出す、おすすめの一言（例: `50kg × 12回・3セット・RPE 7〜8`）。
 * 入れておいた値を直したあとでも、もとのおすすめが見えるようにするため。
 */
fun recommendationSummaryOf(advice: ExerciseAdvice): String = listOfNotNull(
    advice.target.trim().ifEmpty { null },
    advice.sets?.takeIf { it > 0 }?.let { "${it}セット" },
    advice.rpe.trim().ifEmpty { null }?.let { "RPE $it" },
).joinToString("・")
