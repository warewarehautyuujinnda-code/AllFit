package com.hinata.fitlog.data

import java.time.LocalDate
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class JudgmentRulesTest {

    /** ラズパイの GET /api/judgment が実際に返した形（種目と週のセット数は短くしてある） */
    private val response = """
        {
          "ok": true,
          "schema_version": 1,
          "judgment": {
            "date": "2026-12-16",
            "readiness": {
              "flags": [
                {
                  "key": "sleep",
                  "text": "睡眠が 5時間22分（6時間未満）"
                },
                {
                  "key": "rhr",
                  "text": "安静時心拍 63 bpm（いつもより +6）"
                }
              ],
              "label": "控えめ",
              "metrics": {
                "hrv": 45.9,
                "hrv_baseline": 44.1,
                "hrv_nights": 26,
                "rhr": 63,
                "rhr_baseline": 56.6,
                "sleep_minutes": 322
              },
              "notes": [],
              "status": "easy",
              "strong": false
            },
            "strength": {
              "day": "back_day",
              "done": false,
              "exercises": [
                {
                  "action": "据え置き",
                  "exercise": "ラットプルダウン",
                  "kind": "多関節",
                  "last": "50kg × 12/12/12回（最後 RPE 8）",
                  "reason": "重さを上げる条件はそろっていますが、今日は控えめの日なので次回にします",
                  "rep_range": "6〜12",
                  "rpe": "7〜8",
                  "sets": 3,
                  "target": "50kg × 12回"
                },
                {
                  "action": "回数を伸ばす",
                  "exercise": "シーテッドロー",
                  "kind": "多関節",
                  "last": "45kg × 11/10/9回（最後 RPE 9）",
                  "reason": "上限（12回）に届いていないセットを+1回",
                  "rep_range": "6〜12",
                  "rpe": "7〜8",
                  "sets": 3,
                  "target": "45kg × 12/11/10回"
                }
              ],
              "label": "背中・二頭",
              "message": "今日は 背中・二頭（控えめ）",
              "next": "背中・二頭",
              "notes": [
                "控えめの日：セット数はそのまま、余力を1回多く残し、重さは上げない",
                "肩（後ろ）を 2〜4 セット足す（リアレイズ・フェイスプルなど）"
              ],
              "template_date": "2026-12-09",
              "today": true
            },
            "run": {
              "message": "今日はランの予定はありません（今週1/2回）",
              "notes": [],
              "today": false
            },
            "weekly_sets": [
              {
                "part": "胸",
                "sets_per_week": 6.0,
                "status": "少なめ",
                "target": "10〜16"
              },
              {
                "part": "背中",
                "sets_per_week": 6.0,
                "status": "少なめ",
                "target": "10〜16"
              }
            ],
            "deload": {
              "exercises": [],
              "message": null
            },
            "nutrition": {
              "messages": [
                "たんぱく質は 体重1kgあたり 1.6g で目安の範囲内です",
                "体重の7日平均が先週より +0.31%。目安（+0.25〜0.5%）の範囲内（1週だけでは揺れの範囲なので、2〜3週の流れで判断）"
              ],
              "protein_g_per_kg": 1.61,
              "weight_change_pct": 0.31
            },
            "computed_at": "2026-12-13T18:23:02+09:00"
          }
        }
    """.trimIndent()

    private val tokyo = ZoneId.of("Asia/Tokyo")

    private fun cachedFromResponse(fetchedAt: String = "2026-12-16T07:30:05+09:00"): CachedJudgment =
        CachedJudgment(JudgmentRules.extractJudgment(response).getOrThrow(), fetchedAt)

    @Test
    fun `ラズパイの返事から判定を取り出して読める`() {
        val json = JudgmentRules.extractJudgment(response).getOrThrow()
        val j = JudgmentRules.parse(json)!!
        assertEquals("2026-12-16", j.date)
        assertEquals("easy", j.readiness.status)
        assertEquals("控えめ", j.readiness.label)
        assertEquals(listOf("睡眠が 5時間22分（6時間未満）", "安静時心拍 63 bpm（いつもより +6）"), j.readiness.flags.map { it.text })
        assertTrue(j.strength.today)
        assertEquals("今日は 背中・二頭（控えめ）", j.strength.message)
        assertEquals("ラットプルダウン", j.strength.exercises[0].exercise)
        assertEquals("50kg × 12回", j.strength.exercises[0].target)
        assertEquals(3, j.strength.exercises[0].sets)
        assertEquals("45kg × 12/11/10回", j.strength.exercises[1].target)
        assertEquals("7〜8", j.strength.exercises[0].rpe)
        assertEquals("据え置き", j.strength.exercises[0].action)
        assertEquals("今日はランの予定はありません（今週1/2回）", j.run.message)
        assertNull(j.deload?.message)
    }

    @Test
    fun `ok でない返事は理由つきで失敗にする`() {
        val result = JudgmentRules.extractJudgment("""{"ok": false, "message": "判定できませんでした"}""")
        assertTrue(result.isFailure)
        assertEquals("サーバーが判定を返しませんでした", result.exceptionOrNull()?.message)
    }

    @Test
    fun `ラズパイのほうが新しい形なら アプリの更新を促す`() {
        val newer = response.replace("\"schema_version\": 1", "\"schema_version\": 2")
        val result = JudgmentRules.extractJudgment(newer)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()!!.message!!.contains("FitLog を新しく"))
    }

    @Test
    fun `判定が入っていない・JSONでない返事は失敗にする`() {
        assertTrue(JudgmentRules.extractJudgment("""{"ok": true, "schema_version": 1}""").isFailure)
        assertTrue(JudgmentRules.extractJudgment("<html>Not Found</html>").isFailure)
        assertTrue(JudgmentRules.extractJudgment("""{"ok": true, "judgment": {"date": "2026-12-16"}}""").isFailure)
    }

    @Test
    fun `今日の判定なら isToday で 日付と取得時刻を出す`() {
        val ui = JudgmentRules.uiStateOf(
            configured = true,
            cached = cachedFromResponse(),
            today = LocalDate.of(2026, 12, 16),
            zone = tokyo,
        )
        assertNotNull(ui.judgment)
        assertTrue(ui.isToday)
        assertEquals("12/16（水）", ui.dateLabel)
        assertEquals("12/16 7:30", ui.fetchedAtLabel)
    }

    @Test
    fun `前の日の判定は 今日の判定ではないと分かるようにする`() {
        val ui = JudgmentRules.uiStateOf(
            configured = true,
            cached = cachedFromResponse(),
            today = LocalDate.of(2026, 12, 17),
            zone = tokyo,
        )
        assertNotNull(ui.judgment)
        assertFalse(ui.isToday)
        assertEquals("12/16（水）", ui.dateLabel)
    }

    @Test
    fun `まだ取れていない・保存が壊れているときは 判定を出さない`() {
        val none = JudgmentRules.uiStateOf(configured = true, cached = null, today = LocalDate.of(2026, 12, 16))
        assertNull(none.judgment)
        assertFalse(none.isToday)
        val broken = JudgmentRules.uiStateOf(
            configured = true,
            cached = CachedJudgment("{壊れた", "2026-12-16T07:30:05+09:00"),
            today = LocalDate.of(2026, 12, 16),
        )
        assertNull(broken.judgment)
    }

    @Test
    fun `送り先が未設定なら そのことをカードに渡す`() {
        val ui = JudgmentRules.uiStateOf(configured = false, cached = null, today = LocalDate.of(2026, 12, 16))
        assertFalse(ui.configured)
    }

    @Test
    fun `取得時刻は UTC で保存されていても日本時間で出す`() {
        assertEquals("12/16 7:30", JudgmentRules.fetchedAtLabel("2026-12-15T22:30:00Z", tokyo))
        assertEquals("12/16 7:30", JudgmentRules.fetchedAtLabel("2026-12-16T07:30:59.123456+09:00", tokyo))
        assertNull(JudgmentRules.fetchedAtLabel("", tokyo))
    }

    @Test
    fun `取りに行く先は送り先の後ろに api judgment を付ける`() {
        assertEquals("http://192.168.11.6:5001/api/judgment", JudgmentRules.judgmentUrl("http://192.168.11.6:5001/"))
    }

    @Test
    fun `しるしと判断の名前`() {
        assertEquals("✓", JudgmentRules.glyphOf("normal"))
        assertEquals("!", JudgmentRules.glyphOf("easy"))
        assertEquals("休", JudgmentRules.glyphOf("recovery"))
        assertEquals("?", JudgmentRules.glyphOf("nodata"))
        assertEquals("↑ 重さを上げる", JudgmentRules.actionLabel("重さを上げる"))
        assertEquals("初回", JudgmentRules.actionLabel("初回"))
    }
}
