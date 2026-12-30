package io.github.metapbl.shiftwidget

import android.content.Context
import android.content.SharedPreferences
import java.time.LocalDate

/**
 * 위젯 설정값 보관. 개인 정보는 기기 안 SharedPreferences 에만 두고 어디에도 내보내지 않는다.
 */
object ShiftConfig {

    private const val PREFS = "shift_widget_settings"
    private const val KEY_CALENDARS = "calendar_ids"
    private const val KEY_HIRE = "hire_date"
    private const val KEY_LEAVE_BASIS = "leave_basis"
    private const val KEY_TRANSPARENCY = "widget_transparency"

    private fun prefs(context: Context): SharedPreferences =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    /** 고른 캘린더 id 집합. 한 번도 고른 적이 없으면 null. */
    fun calendarIds(context: Context): Set<Long>? {
        val raw = prefs(context).getStringSet(KEY_CALENDARS, null) ?: return null
        return raw.mapNotNull { it.toLongOrNull() }.toSet()
    }

    fun setCalendarIds(context: Context, ids: Set<Long>) {
        prefs(context).edit()
            .putStringSet(KEY_CALENDARS, ids.map { it.toString() }.toSet())
            .apply()
    }

    fun hireDate(context: Context): LocalDate? {
        val raw = prefs(context).getString(KEY_HIRE, null) ?: return null
        return try {
            LocalDate.parse(raw)
        } catch (e: Exception) {
            null
        }
    }

    fun setHireDate(context: Context, date: LocalDate?) {
        val editor = prefs(context).edit()
        if (date == null) editor.remove(KEY_HIRE) else editor.putString(KEY_HIRE, date.toString())
        editor.apply()
    }

    /** 연차 기준. 고른 적이 없으면 입사일. */
    fun leaveBasis(context: Context): LeaveBasis =
        if (prefs(context).getString(KEY_LEAVE_BASIS, null) == "jan1") LeaveBasis.JAN1 else LeaveBasis.HIRE

    fun setLeaveBasis(context: Context, basis: LeaveBasis) {
        prefs(context).edit().putString(KEY_LEAVE_BASIS, basis.name.lowercase()).apply()
    }

    /** 위젯 배경 투명도 %, 0~100의 10 단위(v1.2.6) — MyWeather·MyTicker 와 같은 기준. */
    fun transparency(context: Context): Int =
        prefs(context).getInt(KEY_TRANSPARENCY, 0).takeIf { it in 0..100 step 10 } ?: 0

    fun setTransparency(context: Context, percent: Int) {
        prefs(context).edit().putInt(KEY_TRANSPARENCY, percent).apply()
    }
}
