package com.hinata.fitlog.data

import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GoogleHealthRulesTest {

    /** ラズパイの GET /api/google-health が返す形（fitlog-server v9 と合わせた契約） */
    private val response = """
        {
          "ok": true,
          "schema_version": 1,
          "generated_at": "2026-12-14T12:05:00+09:00",
          "from": "2025-11-11",
          "to": "2026-12-14",
          "last_fetched_at": "2026-12-14T12:04:58+09:00",
          "refresh": {"done": true, "failed": false, "message": "Google Health から取り直しました（食事 3件・運動 1件）"},
          "nutrition": [
            {"id": "n2", "eaten_at": "2026-12-14T12:30:00+09:00", "date": "2026-12-14", "meal_type": "LUNCH",
             "name": "カレーライス", "serving_amount": 1.0, "serving_unit": "皿",
             "kcal": 750.4, "protein_g": 20.1, "fat_g": 25.0, "carb_g": 100.0, "fiber_g": null},
            {"id": "n1", "eaten_at": "2026-12-14T07:10:00+09:00", "date": "2026-12-14", "meal_type": null,
             "name": null, "serving_amount": null, "serving_unit": null,
             "kcal": null, "protein_g": null, "fat_g": null, "carb_g": null, "fiber_g": null,
             "new_field_from_future": 1}
          ],
          "exercise": [
            {"id": "e1", "start_at": "2026-12-13T07:00:00+09:00", "end_at": "2026-12-13T07:30:00+09:00",
             "date": "2026-12-13", "type": "RUNNING", "title": "ランニング",
             "distance_km": 5.02, "kcal": 320.0, "active_minutes": 28.5, "avg_hr": 150},
            {"id": "e2", "start_at": "2026-12-12T18:00:00+09:00", "end_at": "2026-12-12T18:40:00+09:00",
             "date": "2026-12-12", "type": "WALKING", "title": null,
             "distance_km": null, "kcal": null, "active_minutes": null, "avg_hr": null}
          ]
        }
    """.trimIndent()

    @Test
    fun `返事から食事と運動を読める（null と知らない項目があっても落ちない）`() {
        val parsed = GoogleHealthRules.parse(response).getOrThrow()
        val data = parsed.data
        assertEquals("2026-12-14T12:04:58+09:00", data.lastFetchedAt)
        assertEquals(2, data.nutrition.size)
        val lunch = data.nutrition.first()
        assertEquals("n2", lunch.id)
        assertEquals("LUNCH", lunch.mealType)
        assertEquals(750.4, lunch.kcal!!, 1e-9)
        assertEquals(20.1, lunch.proteinG!!, 1e-9)
        assertNull(data.nutrition[1].kcal)
        assertEquals(2, data.exercise.size)
        assertTrue(data.exercise[0].isRun)
        assertFalse(data.exercise[1].isRun)
        assertEquals("Google Health から取り直しました（食事 3件・運動 1件）", parsed.refreshMessage)
        assertFalse(parsed.refreshFailed)
    }

    @Test
    fun `取り直しに失敗したことが分かる`() {
        val body = """{"ok": true, "schema_version": 1, "refresh": {"done": false, "failed": true,
            "message": "取り直せませんでした（HTTP 401）"}, "nutrition": [], "exercise": []}"""
        val parsed = GoogleHealthRules.parse(body).getOrThrow()
        assertTrue(parsed.refreshFailed)
        assertEquals("取り直せませんでした（HTTP 401）", parsed.refreshMessage)
    }

    @Test
    fun `取り直しを頼まなかった返事でも読める`() {
        val body = """{"ok": true, "schema_version": 1, "refresh": null, "nutrition": [], "exercise": []}"""
        val parsed = GoogleHealthRules.parse(body).getOrThrow()
        assertFalse(parsed.refreshFailed)
        assertNull(parsed.refreshMessage)
    }

    @Test
    fun `失敗の返事・新しすぎる形・壊れた形は理由つきで失敗にする`() {
        val notOk = GoogleHealthRules.parse("""{"ok": false, "message": "合言葉（APIトークン）が違います"}""")
        assertEquals("合言葉（APIトークン）が違います", notOk.exceptionOrNull()?.message)

        val newer = GoogleHealthRules.parse("""{"ok": true, "schema_version": 2, "nutrition": [], "exercise": []}""")
        assertTrue(newer.exceptionOrNull()!!.message!!.contains("FitLog を新しく"))

        val broken = GoogleHealthRules.parse("""{"ok": true, "nutrition": [{"kcal": 1}]}""")
        assertTrue(broken.isFailure)

        assertTrue(GoogleHealthRules.parse("<html>").isFailure)
    }

    @Test
    fun `取りに行く先は直近400日分で、取り直しも頼める`() {
        assertEquals(
            "http://192.168.11.6:5001/api/google-health?days=400&refresh=1",
            GoogleHealthRules.url("http://192.168.11.6:5001/", refresh = true),
        )
        assertEquals(
            "http://192.168.11.6:5001/api/google-health?days=400",
            GoogleHealthRules.url("http://192.168.11.6:5001", refresh = false),
        )
    }

    @Test
    fun `保存した写しをそのまま読み戻せる`() {
        val data = GoogleHealthRules.parse(response).getOrThrow().data
        val cache = CachedGoogleHealth("http://192.168.11.6:5001", "2026-12-14T12:05:03+09:00", data)
        assertEquals(cache, GoogleHealthRules.decodeCache(GoogleHealthRules.encodeCache(cache)))
        assertNull(GoogleHealthRules.decodeCache("壊れたファイル"))
    }

    @Test
    fun `送り先が変わったら前のラズパイの写しは出さない`() {
        val data = GoogleHealthData(nutrition = emptyList())
        val cache = CachedGoogleHealth("http://192.168.11.6:5001", "2026-12-14T12:05:03+09:00", data)
        val same = ServerSettings(baseUrl = "192.168.11.6:5001/", token = "t")
        val other = ServerSettings(baseUrl = "http://192.168.11.7:5001", token = "t")
        val noToken = ServerSettings(baseUrl = "http://192.168.11.6:5001", token = "")
        assertNotNull(GoogleHealthRules.visibleData(cache, same))
        assertNull(GoogleHealthRules.visibleData(cache, other))
        assertNull(GoogleHealthRules.visibleData(cache, noToken))
        assertNull(GoogleHealthRules.visibleData(null, same))
    }

    @Test
    fun `画面に出す状態`() {
        val zone = ZoneId.of("Asia/Tokyo")
        val cache = CachedGoogleHealth("http://192.168.11.6:5001", "2026-12-14T03:05:03Z", GoogleHealthData())
        val settings = ServerSettings(baseUrl = "http://192.168.11.6:5001", token = "t")

        val ui = GoogleHealthRules.statusOf(settings, cache, refreshing = true, message = "つながりませんでした", zone = zone)
        assertTrue(ui.configured)
        assertEquals("12/14 12:05", ui.fetchedAtLabel)
        assertTrue(ui.refreshing)
        assertEquals("つながりませんでした", ui.message)

        val notConfigured = GoogleHealthRules.statusOf(ServerSettings(), cache, false, null, zone)
        assertFalse(notConfigured.configured)
        assertNull(notConfigured.fetchedAtLabel)
    }

    @Test
    fun `食事の時刻と種類の表示`() {
        val zone = ZoneId.of("Asia/Tokyo")
        assertEquals("12:30", GoogleHealthRules.clockLabel("2026-12-14T12:30:00+09:00", zone))
        assertEquals("7:05", GoogleHealthRules.clockLabel("2026-12-13T22:05:00Z", zone))
        assertNull(GoogleHealthRules.clockLabel("不明", zone))
        assertEquals("朝食", GoogleHealthRules.mealTypeLabel("BREAKFAST"))
        assertEquals("昼食", GoogleHealthRules.mealTypeLabel("lunch"))
        assertEquals("夕食", GoogleHealthRules.mealTypeLabel("DINNER"))
        assertEquals("間食", GoogleHealthRules.mealTypeLabel("SNACK"))
        assertNull(GoogleHealthRules.mealTypeLabel("MEAL_TYPE_UNSPECIFIED"))
        assertNull(GoogleHealthRules.mealTypeLabel(null))
    }
}
