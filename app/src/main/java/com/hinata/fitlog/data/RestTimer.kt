package com.hinata.fitlog.data

import android.app.AlarmManager
import android.content.Context
import android.media.AudioAttributes
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import androidx.core.content.edit
import com.hinata.fitlog.domain.REST_SECONDS
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * セット間の休憩タイマー。終わったら振動で知らせる。
 *
 * 画面が消えていても動くよう AlarmManager を使う。受け取り手をアプリの中に置く形（OnAlarmListener）なら、
 * 「アラームとリマインダー」の許可が要らない。そのかわり、別のアプリを開いているあいだは
 * Android が止めて、振動しないことがある。
 */
class RestTimer(context: Context) {
    private val prefs = context.getSharedPreferences("fitlog_rest_timer", Context.MODE_PRIVATE)
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val vibrator = context.getSystemService(Vibrator::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private val listener = AlarmManager.OnAlarmListener { vibrate() }

    private val _endsAt = MutableStateFlow<Long?>(null)

    /** 休憩が終わる時刻（SystemClock.elapsedRealtime）。計っていなければ null */
    val endsAt: StateFlow<Long?> = _endsAt.asStateFlow()

    private val _seconds = MutableStateFlow(prefs.getInt(KEY_SECONDS, DEFAULT_SECONDS).takeIf { it in REST_SECONDS } ?: DEFAULT_SECONDS)

    /** 選んである休憩時間（秒） */
    val seconds: StateFlow<Int> = _seconds.asStateFlow()

    fun setSeconds(value: Int) {
        prefs.edit { putInt(KEY_SECONDS, value) }
        _seconds.value = value
    }

    fun start() = schedule(SystemClock.elapsedRealtime() + _seconds.value * 1000L)

    /** 計っている途中なら残りに、終わったあとなら今から足す */
    fun extend(sec: Int) = schedule(maxOf(_endsAt.value ?: 0L, SystemClock.elapsedRealtime()) + sec * 1000L)

    fun stop() {
        alarmManager.cancel(listener)
        _endsAt.value = null
    }

    private fun schedule(at: Long) {
        alarmManager.cancel(listener)
        alarmManager.setExact(AlarmManager.ELAPSED_REALTIME_WAKEUP, at, "fitlog:rest", listener, handler)
        _endsAt.value = at
    }

    private fun vibrate() {
        // アラーム扱いにしないと、画面が消えているときに振動が止められる
        vibrator?.vibrate(
            VibrationEffect.createWaveform(longArrayOf(0, 400, 200, 400), -1),
            AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build(),
        )
    }

    private companion object {
        const val KEY_SECONDS = "seconds"
        const val DEFAULT_SECONDS = 90
    }
}
