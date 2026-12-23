package com.hinata.fitlog.domain

import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.data.MENU_EASY
import com.hinata.fitlog.data.MENU_NORMAL
import com.hinata.fitlog.data.RunAdvice
import com.hinata.fitlog.data.StrengthMenu
import com.hinata.fitlog.data.StrengthOption
import com.hinata.fitlog.data.TodayJudgment
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import kotlin.math.roundToInt

/**
 * 今日の筋トレのメニューを、本人が選んだ部位・時間・調子に合わせる（FR-18）。
 *
 * 重さ・回数はラズパイが選択肢ごとに決めたものを使い、ここでは変えない。ここで決めるのは
 * 「どの種目を何セットやるか」だけで、セット数を変えたら目標の回数の並びと注意書きも合わせる。
 * Android に依存しない素の Kotlin なので、単体テスト（TodayMenuTest）でそのまま確かめられる。
 */

/** 本人が選んだもの。null は「選んでいない（ラズパイのおすすめのまま）」 */
data class MenuChoice(
    val day: String? = null,
    /** 今日使える時間（分）。null はいつもどおり */
    val minutes: Int? = null,
    /** [MENU_NORMAL] / [MENU_EASY] */
    val intensity: String? = null,
)

/** いつ選んだかも一緒に持つ。前の日に選んだものは使わない */
data class SavedMenuChoice(val date: String?, val choice: MenuChoice) {
    fun on(today: LocalDate): MenuChoice = if (date == today.toString()) choice else MenuChoice()
}

/** 時間の選択肢（分） */
val MENU_MINUTES = listOf(20, 30, 45, 60, 90)

/** メニューの1種目。[change] はいつもと違うところの説明（例: いつもは3セット）。無ければ null */
data class PlannedExercise(val advice: ExerciseAdvice, val change: String? = null)

data class TodayMenu(
    val choice: MenuChoice,
    val options: List<StrengthOption>,
    /** 表示している部位。休みの日などでまだ選んでいなければ null */
    val selectedDay: String?,
    val intensity: String,
    val message: String,
    val exercises: List<PlannedExercise>,
    val notes: List<String>,
    /** 時間に合わせて外した種目の名前 */
    val removed: List<String>,
    /** 例: 約28分・6セット（いつもは約41分・9セット） */
    val summary: String?,
    val run: RunAdvice,
)

/**
 * 選び直せないとき（ラズパイが v12 より古い・今日はもう記録済み・前の日の判定しか無い）は null。
 * そのときはラズパイの判定をそのまま出す。前の日の判定は、体調もおすすめの部位も今日のものではないので選ばせない。
 */
fun todayMenuOf(judgment: TodayJudgment, choice: MenuChoice, today: LocalDate): TodayMenu? {
    if (judgment.date != today.toString()) return null
    val strength = judgment.strength
    val options = strength.options.orEmpty()
    if (options.isEmpty()) return null

    val recommended = options.firstOrNull { it.recommended }
    val option = options.firstOrNull { it.day == choice.day } ?: recommended
    val intensity = choice.intensity ?: strength.defaultIntensity
    val menu = option?.menus?.get(intensity) ?: option?.menus?.get(MENU_NORMAL)
    if (option == null || menu == null) {
        return TodayMenu(
            choice, options, selectedDay = null, intensity = intensity,
            message = strength.message, exercises = emptyList(),
            notes = strength.notes + "それでもやりたい日は、部位を選ぶとメニューが出ます",
            removed = emptyList(), summary = null, run = judgment.run,
        )
    }

    val warmup = strength.warmupMinutes
    val cautions = listOfNotNull(restCaution(option, today)) + option.cautions
    val usual = menu.exercises.map { Slot(it, setsOf(it)) }
    val fitted = choice.minutes?.let {
        fitToTime(
            menu, option.mainPart, it.toDouble() - warmup, strength.sessionSetsCap,
            // 軽めの日や注意が出ている日（前回から日が浅いなど）は、時間があっても量を増やさない
            canAdd = intensity != MENU_EASY && cautions.isEmpty(),
        )
    } ?: usual
    val isOwnPick = option != recommended
    val unchanged = !isOwnPick && choice.minutes == null && intensity == strength.defaultIntensity

    val usualNames = usual.map { it.advice.exercise }
    return TodayMenu(
        choice = choice,
        options = options,
        selectedDay = option.day,
        intensity = intensity,
        message = if (unchanged) strength.message else buildString {
            append("今日は ${option.label}")
            val how = listOfNotNull(choice.minutes?.let { "${it}分" }, "軽め".takeIf { intensity == MENU_EASY })
            if (how.isNotEmpty()) append("（${how.joinToString("・")}）")
        },
        exercises = fitted.map { it.toPlanned(isExtra = it.advice.exercise !in usualNames) },
        notes = if (unchanged) strength.notes else
            cautions + menu.notes +
                // 「あと何セット足す」は、時間を決めた日の案内としては矛盾する
                // 注意が出ている日も、増やす案内は出さない
                (if (choice.minutes == null && cautions.isEmpty()) menu.volumeNotes else emptyList()),
        removed = usualNames - fitted.map { it.advice.exercise }.toSet(),
        summary = summaryOf(fitted, usual, warmup),
        run = if (unchanged) judgment.run else option.run ?: judgment.run,
    )
}

/** 前にやった日から日が浅いときの注意。判定を取った日ではなく、今日から数える */
private fun restCaution(option: StrengthOption, today: LocalDate): String? {
    val last = option.lastDate?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return null
    val days = ChronoUnit.DAYS.between(last, today)
    if (days >= option.minRestDays) return null
    return "前回の${option.label}から${days}日です。同じ部位は${option.minRestDays}日以上あけるのが目安です"
}

/** 時間の合計が分からないので、セット数の無い種目は3セットとみなす */
private fun setsOf(advice: ExerciseAdvice): Int = advice.sets?.takeIf { it > 0 } ?: 3

private data class Slot(val advice: ExerciseAdvice, val sets: Int) {
    val minutes: Double get() = if (sets == 0) 0.0 else advice.setupMinutes + advice.minutesPerSet * sets

    fun toPlanned(isExtra: Boolean): PlannedExercise {
        val usual = setsOf(advice)
        return PlannedExercise(
            advice = if (sets == usual) advice else advice.copy(sets = sets, target = resizeTarget(advice.target, sets)),
            change = when {
                isExtra -> "時間があるので追加"
                sets != usual -> "いつもは${usual}セット"
                else -> null
            },
        )
    }
}

private fun summaryOf(slots: List<Slot>, usual: List<Slot>, warmup: Double): String? {
    if (slots.isEmpty()) return null
    fun text(list: List<Slot>) = "約${(warmup + list.sumOf { it.minutes }).roundToInt()}分・${list.sumOf { it.sets }}セット"
    val now = "${text(slots)}（ウォームアップこみ）"
    return if (slots == usual) now else "$now　いつもは${text(usual)}"
}

/** 時間が足りなくても、まずはこのセット数まで残す */
private const val MIN_SETS = 2

/** 時間が余ったときに足す種目のセット数の上限 */
private const val EXTRA_SETS = 3

/**
 * [budget] 分に収まるように、種目とセット数を決める。並び順はいつものまま。
 *
 * 足りないとき: 大事な種目（その日の中心の部位の多関節種目 → 中心の部位 → それ以外）を残す。
 *   まずセットを1つずつ減らし、全部が [MIN_SETS] になったら大事でないほうから外す。外して余った時間はセットに戻す。
 * 余るとき: 中心の部位を1セットずつ増やし、まだ余れば最近やった別の種目を足す。1部位 [cap] セットは超えない。
 */
private fun fitToTime(
    menu: StrengthMenu,
    mainPart: String,
    budget: Double,
    cap: Int,
    canAdd: Boolean,
): List<Slot> {
    val slots = menu.exercises.map { Slot(it, setsOf(it)) }.toMutableList()
    val priority = slots.indices.sortedBy { i ->
        val e = slots[i].advice
        when {
            e.part == mainPart && e.kind != "単関節" -> 0
            e.part == mainPart -> 1
            else -> 2
        }
    }
    fun total() = slots.sumOf { it.minutes }
    fun change(i: Int, by: Int) { slots[i] = slots[i].copy(sets = slots[i].sets + by) }
    fun active() = priority.filter { slots[it].sets > 0 }

    val shortened = total() > budget
    while (total() > budget) {
        val most = active().maxOfOrNull { slots[it].sets } ?: break
        when {
            // 同じセット数なら、大事でないほうから減らす
            most > MIN_SETS -> change(active().last { slots[it].sets == most }, -1)
            active().size > 1 -> active().last().let { change(it, -slots[it].sets) }
            most > 1 -> change(active().single(), -1)
            else -> break
        }
    }
    if (shortened) {
        // 種目を外して空いた時間を、大事な種目から順に戻す
        while (true) {
            val i = active().firstOrNull {
                slots[it].sets < setsOf(slots[it].advice) && total() + slots[it].advice.minutesPerSet <= budget
            } ?: break
            change(i, 1)
        }
        return slots.filter { it.sets > 0 }
    }
    if (!canAdd) return slots

    fun partSets(part: String?) = slots.filter { it.advice.part == part }.sumOf { it.sets }
    for (i in priority) {
        val e = slots[i].advice
        if (e.part == mainPart && partSets(mainPart) < cap && total() + e.minutesPerSet <= budget) change(i, 1)
    }
    for (e in menu.extras) {
        val sets = (minOf(setsOf(e), EXTRA_SETS, cap - partSets(e.part)) downTo MIN_SETS)
            .firstOrNull { total() + Slot(e, it).minutes <= budget } ?: continue
        slots += Slot(e, sets)
    }
    return slots
}

/** 「12/11/10回」のような、セットごとの回数 */
private val REPS_BY_SET = Regex("""\d+(?:\s*/\s*\d+)+(?=\s*回)""")

/**
 * 目標の「12/11/10回」を [sets] セット分にそろえる（減らすときは先頭から、増やすときは最後の回数で埋める）。
 * 記録画面に入れておく行の数（[prefillSetsOf]）は回数の並びからも決まるので、ここをそろえないと外したセットの行が出てしまう。
 */
internal fun resizeTarget(target: String, sets: Int): String = REPS_BY_SET.replace(target) { match ->
    val reps = match.value.split("/").map { it.trim() }
    List(sets) { reps.getOrElse(it) { reps.last() } }.joinToString("/")
}
