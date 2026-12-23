package com.hinata.fitlog.domain

import java.time.Duration
import java.time.Instant
import java.time.ZoneId
import java.time.temporal.ChronoUnit

private val BACKUP_INTERVAL: Duration = Duration.ofDays(7)

/** 自動バックアップをとる時期か。前回が未来の日時（端末の時計がずれていた）なら、止まったままにせずとり直す */
fun isBackupDue(last: Instant?, now: Instant): Boolean =
    last == null || last > now || Duration.between(last, now) >= BACKUP_INTERVAL

/** 最後にバックアップした日の文言。経過は時間ではなく暦日で数える */
fun lastBackupLabel(last: Instant?, now: Instant, zone: ZoneId = ZoneId.systemDefault()): String {
    if (last == null) return "まだありません"
    val days = ChronoUnit.DAYS.between(last.atZone(zone).toLocalDate(), now.atZone(zone).toLocalDate())
    return if (days <= 0) "今日" else "${days}日前"
}
