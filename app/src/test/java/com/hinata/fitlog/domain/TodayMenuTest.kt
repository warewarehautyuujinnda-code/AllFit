package com.hinata.fitlog.domain

import com.hinata.fitlog.data.ExerciseAdvice
import com.hinata.fitlog.data.JudgmentRules
import com.hinata.fitlog.data.MENU_EASY
import com.hinata.fitlog.data.MENU_NORMAL
import com.hinata.fitlog.data.Readiness
import com.hinata.fitlog.data.RunAdvice
import com.hinata.fitlog.data.StrengthAdvice
import com.hinata.fitlog.data.StrengthMenu
import com.hinata.fitlog.data.StrengthOption
import com.hinata.fitlog.data.TodayJudgment
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 部位・時間・調子の選び直し(FR-18)。メニュー・目標の回数・記録画面・注意書き・ランが食い違わないか */
class TodayMenuTest {
    private val today = LocalDate.of(2026, 12, 23)

    private fun ex(name: String, part: String, kind: String = "多関節", sets: Int = 3, target: String = "50kg × 12/11/10回") =
        ExerciseAdvice(name, "回数を伸ばす", target, sets, part = part, kind = kind,
            minutesPerSet = if (kind == "多関節") 3.0 else 2.0, setupMinutes = 1.5)

    private val bench = ex("ベンチプレス", "chest")
    private val fly = ex("ダンベルフライ", "chest", "単関節")
    private val pushDown = ex("プレスダウン", "arm", "単関節")
    private val side = ex("サイドレイズ", "shoulder", "単関節")

    // いつものメニュー: ウォームアップ5 + ベンチ10.5 + フライ7.5 + プレスダウン7.5 = 30.5分
    private val chestMenu = StrengthMenu(
        listOf(pushDown, bench, fly), extras = listOf(side), notes = listOf("メモ"), volumeNotes = listOf("あと4セット足す"),
    )
    private val judgment = TodayJudgment(
        date = "$today",
        readiness = Readiness("normal", "通常"),
        strength = StrengthAdvice(
            today = true, message = "今日は 胸・三頭", exercises = chestMenu.exercises, notes = listOf("元の注意"),
            options = listOf(
                StrengthOption("chest_day", "胸・三頭", "chest", recommended = true, lastDate = "2026-12-16",
                    menus = mapOf(MENU_NORMAL to chestMenu, MENU_EASY to chestMenu.copy(notes = listOf("控えめ"))),
                    run = RunAdvice(message = "胸の日のラン")),
                StrengthOption("leg_day", "脚", "leg", lastDate = "2026-12-22",
                    menus = mapOf(MENU_NORMAL to StrengthMenu(listOf(ex("スクワット", "leg")))),
                    run = RunAdvice(message = "脚の日のラン")),
            ),
        ),
        run = RunAdvice(message = "元のラン"),
    )

    private fun menu(choice: MenuChoice, j: TodayJudgment = judgment) = todayMenuOf(j, choice, today)!!
    private fun TodayMenu.sets() = exercises.associate { it.advice.exercise to it.advice.sets }

    /** 画面に出す「約◯分」 */
    private fun TodayMenu.minutes() = Regex("""約(\d+)分""").find(summary!!)!!.groupValues[1].toInt()

    @Test
    fun `何も選ばなければラズパイの判定のまま`() {
        val m = menu(MenuChoice())
        assertEquals("今日は 胸・三頭", m.message)
        assertEquals(listOf("元の注意"), m.notes)
        assertEquals("元のラン", m.run.message)
        assertEquals(chestMenu.exercises, m.exercises.map { it.advice })
        assertTrue(m.removed.isEmpty())
    }

    @Test
    fun `どの時間を選んでも時間に収まる`() {
        for (minutes in MENU_MINUTES) {
            val m = menu(MenuChoice(minutes = minutes))
            assertTrue("${minutes}分で ${m.summary}", m.minutes() <= minutes)
            assertTrue(m.exercises.isNotEmpty())
        }
    }

    @Test
    fun `短い日は中心の部位の多関節種目を残し外した種目を知らせる`() {
        val m = menu(MenuChoice(minutes = 20))
        assertTrue("ベンチプレス" in m.sets())
        assertEquals(listOf("プレスダウン"), m.removed)
        assertEquals(chestMenu.exercises.size, m.exercises.size + m.removed.size)
    }

    @Test
    fun `セットを減らしたら目標の回数と記録画面の行も同じ数になる`() {
        for (minutes in MENU_MINUTES) for (e in menu(MenuChoice(minutes = minutes)).exercises.map { it.advice }) {
            assertEquals("${minutes}分の${e.exercise} ${e.target}", e.sets, prefillSetsOf(e).size)
        }
        assertEquals("50kg × 12/11回", resizeTarget("50kg × 12/11/10回", 2))
        assertEquals("自重 × 9/8/8/8回", resizeTarget("自重 × 9/8回", 4))
        assertEquals("50kg × 6〜12回", resizeTarget("50kg × 6〜12回", 2))
        assertEquals("50kg × 12回", resizeTarget("50kg × 12回", 2))
    }

    @Test
    fun `時間を決めた日はセットを足す案内を出さない`() {
        assertTrue("あと4セット足す" !in menu(MenuChoice(minutes = 20)).notes)
        assertTrue("あと4セット足す" in menu(MenuChoice(intensity = MENU_EASY)).notes)
    }

    @Test
    fun `時間が余れば中心の部位と最近の種目を足すが上限は超えない`() {
        val m = menu(MenuChoice(minutes = 90))
        assertEquals(mapOf("プレスダウン" to 3, "ベンチプレス" to 4, "ダンベルフライ" to 4, "サイドレイズ" to 3), m.sets())
        assertEquals("時間があるので追加", m.exercises.last().change)
        val capped = judgment.copy(strength = judgment.strength.copy(sessionSetsCap = 7))
        assertEquals(7, menu(MenuChoice(minutes = 90), capped).sets().let { it["ベンチプレス"]!! + it["ダンベルフライ"]!! })
    }

    @Test
    fun `軽めの日は時間があっても増やさない`() {
        val m = menu(MenuChoice(minutes = 90, intensity = MENU_EASY))
        assertEquals(9, m.exercises.sumOf { it.advice.sets!! })
        assertTrue("控えめ" in m.notes)
        assertEquals("今日は 胸・三頭（90分・軽め）", m.message)
    }

    @Test
    fun `前回から日が浅い部位は時間があっても増やさない`() {
        assertEquals(mapOf("スクワット" to 3), menu(MenuChoice(day = "leg_day", minutes = 90)).sets())
    }

    @Test
    fun `部位を変えると種目もランも変わり日が浅ければ知らせる`() {
        val m = menu(MenuChoice(day = "leg_day"))
        assertEquals(listOf("スクワット"), m.exercises.map { it.advice.exercise })
        assertEquals("脚の日のラン", m.run.message)
        assertEquals("今日は 脚", m.message)
        assertTrue(m.notes.first().contains("前回の脚から1日です"))
    }

    @Test
    fun `休みの日は選ぶまで種目を出さない`() {
        val rest = judgment.copy(strength = judgment.strength.copy(
            today = false, message = "今日は休み", exercises = emptyList(),
            options = judgment.strength.options!!.map { it.copy(recommended = false) },
        ))
        assertNull(menu(MenuChoice(), rest).selectedDay)
        assertTrue(menu(MenuChoice(minutes = 20), rest).exercises.isEmpty())
        assertEquals("今日は 胸・三頭", menu(MenuChoice(day = "chest_day"), rest).message)
    }

    @Test
    fun `古いラズパイや記録済みの日は選び直しを出さない`() {
        fun options(list: List<StrengthOption>?) = judgment.copy(strength = judgment.strength.copy(options = list))
        assertNull(todayMenuOf(options(null), MenuChoice(), today))
        assertNull(todayMenuOf(options(emptyList()), MenuChoice(), today))
    }

    @Test
    fun `前の日の判定からは選ばせない`() {
        assertNull(todayMenuOf(judgment.copy(date = "2026-12-22"), MenuChoice(day = "leg_day"), today))
    }

    @Test
    fun `前の日に選んだものは使わない`() {
        val saved = SavedMenuChoice("2026-12-22", MenuChoice(day = "leg_day", minutes = 20))
        assertEquals(MenuChoice(), saved.on(today))
        assertEquals(MenuChoice("leg_day", 20), saved.copy(date = "$today").on(today))
    }

    @Test
    fun `ラズパイv12の返事をそのまま読める`() {
        val body = javaClass.getResource("/judgment_v12.json")!!.readText()
        val j = JudgmentRules.parse(JudgmentRules.extractJudgment(body).getOrThrow())!!
        assertEquals(3, j.strength.options!!.size)
        assertTrue(j.strength.options!!.all { it.menus.keys == setOf(MENU_NORMAL, MENU_EASY) })
        val m = todayMenuOf(j, MenuChoice(minutes = 20), LocalDate.parse(j.date))!!
        assertTrue(m.exercises.isNotEmpty() && m.minutes() <= 20)
        assertEquals(m.exercises.map { it.advice.sets }, m.exercises.map { prefillSetsOf(it.advice).size })
    }
}
