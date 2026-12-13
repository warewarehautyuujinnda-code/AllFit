package com.hinata.fitlog.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ServerSyncRulesTest {

    @Test
    fun `http を省いて入力しても付けてそろえる`() {
        assertEquals("http://192.168.11.6:5001", ServerSyncRules.normalizeBase("192.168.11.6:5001"))
    }

    @Test
    fun `前後の空白と末尾のスラッシュは取る`() {
        assertEquals("http://192.168.11.6:5001", ServerSyncRules.normalizeBase("  http://192.168.11.6:5001/ "))
    }

    @Test
    fun `何も入っていなければ null`() {
        assertNull(ServerSyncRules.normalizeBase("   "))
    }

    @Test
    fun `送り先は api_manual`() {
        assertEquals(
            "http://192.168.11.6:5001/api/manual",
            ServerSyncRules.manualUrl("http://192.168.11.6:5001/"),
        )
    }

    @Test
    fun `同じ中身なら同じ指紋、違えば違う指紋`() {
        val a = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.2}]}""")
        val b = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.2}]}""")
        val c = ServerSyncRules.contentHash("""{"weight":[{"id":"1","weight":68.3}]}""")
        assertEquals(a, b)
        assertNotEquals(a, c)
        assertEquals(64, a.length)
    }
}
