package com.hinata.fitlog.domain

import com.hinata.fitlog.data.ExerciseAdvice
import org.junit.Assert.assertEquals
import org.junit.Test

/** ホームの「今日のおすすめ」から記録画面を開くときに入れておくセット */
class StrengthPrefillTest {

    private fun advice(target: String, sets: Int? = 3, rpe: String = "7〜8") =
        ExerciseAdvice(exercise = "ラットプルダウン", action = "据え置き", target = target, sets = sets, rpe = rpe)

    @Test
    fun `同じ重さと回数なら セット数の分だけ同じ行を作る`() {
        assertEquals(
            List(3) { PrefillSet("50", "12") },
            prefillSetsOf(advice("50kg × 12回")),
        )
    }

    @Test
    fun `セットごとの回数は 1セット目から順に入れる`() {
        assertEquals(
            listOf(PrefillSet("45", "12"), PrefillSet("45", "11"), PrefillSet("45", "10")),
            prefillSetsOf(advice("45kg × 12/11/10回")),
        )
    }

    @Test
    fun `小数の重さもそのまま入れる`() {
        assertEquals(PrefillSet("52.5", "8"), prefillSetsOf(advice("52.5kg × 8回")).first())
    }

    @Test
    fun `回数が幅のときは 回数を決めつけず空にする`() {
        assertEquals(
            List(3) { PrefillSet("52.5", "") },
            prefillSetsOf(advice("52.5kg × 6〜12回")),
        )
        assertEquals(PrefillSet("20", ""), prefillSetsOf(advice("20kg × 8~12回")).first())
    }

    @Test
    fun `重さが書かれていなければ 重さは空にする`() {
        assertEquals(
            List(2) { PrefillSet("", "10") },
            prefillSetsOf(advice("自重 × 10回", sets = 2)),
        )
    }

    @Test
    fun `セット数が無ければ セットごとの回数の数 それも無ければ1行`() {
        assertEquals(3, prefillSetsOf(advice("45kg × 12/11/10回", sets = null)).size)
        assertEquals(listOf(PrefillSet("50", "12")), prefillSetsOf(advice("50kg × 12回", sets = null)))
    }

    @Test
    fun `セットごとの回数が足りない行は 最後の回数を使う`() {
        assertEquals(
            listOf(PrefillSet("45", "12"), PrefillSet("45", "11"), PrefillSet("45", "11"), PrefillSet("45", "11")),
            prefillSetsOf(advice("45kg × 12/11回", sets = 4)),
        )
    }

    @Test
    fun `読めないおすすめでも 空欄の行で開ける`() {
        assertEquals(List(3) { PrefillSet("", "") }, prefillSetsOf(advice("")))
        assertEquals(listOf(PrefillSet("", "")), prefillSetsOf(advice("フォーム練習", sets = 0)))
    }

    @Test
    fun `セット数が多すぎても 行は10まで`() {
        assertEquals(10, prefillSetsOf(advice("50kg × 12回", sets = 99)).size)
    }

    @Test
    fun `目安の一言は 目標・セット数・RPE を並べる`() {
        assertEquals("50kg × 12回・3セット・RPE 7〜8", recommendationSummaryOf(advice("50kg × 12回")))
        assertEquals("自重 × 10回", recommendationSummaryOf(advice("自重 × 10回", sets = null, rpe = "")))
    }
}
