package com.hinata.fitlog.data

import java.security.MessageDigest

/**
 * 自宅サーバー（ラズパイ）へ送るときの、Android に依存しない決まりごと。
 * JVM の単体テスト（ServerSyncRulesTest）でそのまま確かめられるように、ここにまとめてある。
 */
object ServerSyncRules {

    /**
     * 入力された送り先を「http://IP:ポート」の形にそろえる。
     * "192.168.11.6:5001" のように http:// を省いても通るようにし、前後の空白と末尾の / は取る。
     * 何も入っていなければ null。
     */
    fun normalizeBase(input: String): String? {
        val trimmed = input.trim().trimEnd('/')
        if (trimmed.isEmpty()) return null
        return if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) trimmed else "http://$trimmed"
    }

    /** 記録を送る先（サーバーの POST /api/manual） */
    fun manualUrl(base: String): String = "${base.trimEnd('/')}/api/manual"

    /**
     * 送る中身の指紋（SHA-256 の16進）。前回送れた中身と同じなら、自動ではもう一度送らないために使う。
     */
    fun contentHash(json: String): String =
        MessageDigest.getInstance("SHA-256")
            .digest(json.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }
}
