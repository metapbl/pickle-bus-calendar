package io.github.metapbl.shiftwidget

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset

/**
 * 안드로이드 내장 CalendarContract 로 기기 캘린더(구글 캘린더 포함)를 읽는다.
 * - 제목이 "-" 로 시작하는 일정 → 근무 (예: "-오후")
 * - 그 밖의 일정 → 메모
 */
object CalendarRepo {

    data class CalendarInfo(
        val id: Long,
        val displayName: String,
        val accountName: String,
        val primary: Boolean
    )

    class DayData {
        var shift: String? = null
        val memos: MutableList<String> = mutableListOf()
        var holiday: Boolean = false
    }

    private data class RawEvent(
        val title: String,
        val calendarId: Long,
        val startDay: LocalDate,
        val endDay: LocalDate
    )

    private const val COL_ID = CalendarContract.Calendars._ID
    private const val COL_NAME = CalendarContract.Calendars.CALENDAR_DISPLAY_NAME
    private const val COL_ACCOUNT = CalendarContract.Calendars.ACCOUNT_NAME
    private const val COL_PRIMARY = CalendarContract.Calendars.IS_PRIMARY

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(COL_ID, COL_NAME, COL_ACCOUNT, COL_PRIMARY)
        val list = mutableListOf<CalendarInfo>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection, null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                list.add(
                    CalendarInfo(
                        id = c.getLong(0),
                        displayName = c.getString(1) ?: "",
                        accountName = c.getString(2) ?: "",
                        primary = c.getInt(3) == 1
                    )
                )
            }
        }
        return list.sortedWith(
            compareByDescending<CalendarInfo> { it.primary }.thenBy { it.displayName.lowercase() }
        )
    }

    /** 한 번도 고른 적이 없을 때의 기본값 — 기본 캘린더(보통 구글 계정 기본 캘린더). */
    fun defaultCalendarIds(context: Context): Set<Long> {
        val all = calendars(context)
        val primary = all.filter { it.primary }.map { it.id }.toSet()
        if (primary.isNotEmpty()) return primary
        return all.map { it.id }.toSet()
    }

    fun selectedCalendarIds(context: Context): Set<Long> =
        ShiftConfig.calendarIds(context) ?: defaultCalendarIds(context)

    /** [from, to] 7일치를 날짜별로 묶어 돌려준다. */
    fun dayData(context: Context, from: LocalDate, to: LocalDate): Map<LocalDate, DayData> {
        val result = LinkedHashMap<LocalDate, DayData>()
        var d = from
        while (!d.isAfter(to)) {
            result[d] = DayData()
            d = d.plusDays(1)
        }
        if (!hasPermission(context)) return result

        val ids = selectedCalendarIds(context)
        if (ids.isEmpty()) return result

        val holidayIds = calendars(context)
            .filter { isHolidayCalendar(it.displayName) }
            .map { it.id }
            .toSet()

        for (event in query(context, ids, from, to)) {
            var day = if (event.startDay.isBefore(from)) from else event.startDay
            val last = if (event.endDay.isAfter(to)) to else event.endDay
            while (!day.isAfter(last)) {
                val cell = result[day] ?: DayData().also { result[day] = it }
                if (holidayIds.contains(event.calendarId)) cell.holiday = true
                val title = event.title.trim()
                if (title.startsWith("-")) {
                    val name = title.substring(1).trim()
                    if (name.isNotEmpty() && cell.shift == null) cell.shift = name
                } else if (title.isNotEmpty() && !cell.memos.contains(title)) {
                    cell.memos.add(title)
                }
                day = day.plusDays(1)
            }
        }
        return result
    }

    private fun isHolidayCalendar(name: String): Boolean {
        val n = name.lowercase()
        return n.contains("공휴일") || n.contains("휴일") ||
            n.contains("holiday") || n.contains("祝日") || n.contains("节假日")
    }

    private fun query(
        context: Context,
        ids: Set<Long>,
        from: LocalDate,
        to: LocalDate
    ): List<RawEvent> {
        val zone = ZoneId.systemDefault()
        val beginMs = from.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMs = to.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli()

        val uriBuilder = CalendarContract.Instances.CONTENT_URI.buildUpon()
        ContentUris.appendId(uriBuilder, beginMs)
        ContentUris.appendId(uriBuilder, endMs)
        val uri = uriBuilder.build()

        val projection = arrayOf(
            CalendarContract.Instances.BEGIN,
            CalendarContract.Instances.END,
            CalendarContract.Instances.TITLE,
            CalendarContract.Instances.CALENDAR_ID,
            CalendarContract.Instances.ALL_DAY
        )
        // ids 는 Long 으로 파싱된 값이라 그대로 넣어도 안전하다.
        val selection = CalendarContract.Instances.CALENDAR_ID + " IN (" +
            ids.joinToString(",") + ")"

        val events = mutableListOf<RawEvent>()
        context.contentResolver.query(uri, projection, selection, null, null)?.use { c ->
            while (c.moveToNext()) {
                val begin = c.getLong(0)
                val end = c.getLong(1)
                val title = c.getString(2) ?: ""
                val calendarId = c.getLong(3)
                val allDay = c.getInt(4) != 0

                val startDay = if (allDay) {
                    Instant.ofEpochMilli(begin).atZone(ZoneOffset.UTC).toLocalDate()
                } else {
                    Instant.ofEpochMilli(begin).atZone(zone).toLocalDate()
                }
                var endDay = if (allDay) {
                    if (end > begin) {
                        Instant.ofEpochMilli(end).atZone(ZoneOffset.UTC).toLocalDate().minusDays(1)
                    } else {
                        startDay
                    }
                } else {
                    if (end > begin) {
                        Instant.ofEpochMilli(end - 1).atZone(zone).toLocalDate()
                    } else {
                        startDay
                    }
                }
                if (endDay.isBefore(startDay)) endDay = startDay
                events.add(RawEvent(title, calendarId, startDay, endDay))
            }
        }
        return events
    }
}
