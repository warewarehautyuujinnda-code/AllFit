package com.hinata.fitlog.ui.strength

import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.domain.prefillSetsOf
import com.hinata.fitlog.domain.recommendationSummaryOf

/**
 * ホームの「今日のおすすめ」から筋トレタブへ渡す、「この種目のセット入力画面を、おすすめを入れた状態で開いて」という頼み。
 * ホームと筋トレタブは別の画面なので、アプリのルート（FitLogAppRoot）で受け取るまでの間だけ持つ。
 * 入れておくのは入力欄の値だけで、保存するまで記録は増えない。
 */
data class StrengthInputRequest(
    /** 種目名（ラズパイのおすすめの種目名 = 記録の種目名） */
    val ex: String,
    /** セット入力画面に目安として出す、おすすめの一言（例: 50kg × 12回・3セット・RPE 7〜8） */
    val recommendation: String,
    /** あらかじめ入れておくセット（重量・回数）。RPE は入れない */
    val sets: List<SetDraft>,
    /**
     * 頼みごとの番号。セット入力画面はこの番号が変わったときに入力欄を入れ直す。
     * 同じ種目の入力途中にもう一度タップしたときも、おすすめの値で開き直せるようにするため。
     */
    val id: Long,
)

/** おすすめの種目から、筋トレタブへの頼みを作る */
fun strengthInputRequestOf(
    advice: ExerciseAdvice,
    id: Long = System.currentTimeMillis(),
): StrengthInputRequest = StrengthInputRequest(
    ex = advice.exercise.trim(),
    recommendation = recommendationSummaryOf(advice),
    sets = prefillSetsOf(advice).map { SetDraft(weight = it.weight, reps = it.reps) },
    id = id,
)
