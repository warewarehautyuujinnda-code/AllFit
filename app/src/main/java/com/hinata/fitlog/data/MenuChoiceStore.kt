package com.hinata.fitlog.data

import android.content.Context
import androidx.core.content.edit
import com.hinata.fitlog.domain.MenuChoice
import com.hinata.fitlog.domain.SavedMenuChoice
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * ホームで選んだ、今日の部位・時間・調子の保存先。ジムでアプリを開き直しても残るように端末に置く。
 * 記録ではなくその日かぎりの設定なので、Room にも書き出しJSONにも入れない（次の日には使わない）。
 */
class MenuChoiceStore(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _choice = MutableStateFlow(read())
    val choice: StateFlow<SavedMenuChoice> = _choice.asStateFlow()

    fun save(choice: MenuChoice, today: LocalDate) {
        prefs.edit {
            putString(KEY_DATE, today.toString())
            putString(KEY_DAY, choice.day)
            putInt(KEY_MINUTES, choice.minutes ?: 0)
            putString(KEY_INTENSITY, choice.intensity)
        }
        _choice.value = SavedMenuChoice(today.toString(), choice)
    }

    private fun read() = SavedMenuChoice(
        date = prefs.getString(KEY_DATE, null),
        choice = MenuChoice(
            day = prefs.getString(KEY_DAY, null),
            minutes = prefs.getInt(KEY_MINUTES, 0).takeIf { it > 0 },
            intensity = prefs.getString(KEY_INTENSITY, null),
        ),
    )

    private companion object {
        const val PREFS = "fitlog_today_menu"
        const val KEY_DATE = "date"
        const val KEY_DAY = "day"
        const val KEY_MINUTES = "minutes"
        const val KEY_INTENSITY = "intensity"
    }
}
