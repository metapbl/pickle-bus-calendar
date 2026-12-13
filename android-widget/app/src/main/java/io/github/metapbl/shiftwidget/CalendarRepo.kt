package io.github.metapbl.shiftwidget

import android.Manifest
import android.content.ContentUris
import android.content.Context
import android.content.pm.PackageManager
import android.provider.CalendarContract
import org.json.JSONObject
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
        val accountType: String,
        val ownerAccount: String,
        /** 기기가 IS_PRIMARY 열을 주지 않으면 null. */
        val primary: Boolean?
    )

    /**
     * 위젯 목록의 범위 — **오늘 ~ 오늘의 [DAYS_AFTER]일 후**, 모두 [TOTAL_DAYS]일 (v1.1.4).
     * 목록의 첫 행(인덱스 0)이 **오늘**이고 오늘이 인덱스 [TODAY_INDEX](= 0) 다.
     *
     * v1.1.4 — 지난 30일을 목록에서 빼고 오늘을 **인덱스 0** 에 두었다. 삼성 One UI 런처는 `ListView` 를
     * 늘 인덱스 0 에서 열기 때문에, 오늘이 0번이면 지연 스크롤 보정 없이도 **항상 오늘이 목록 1번**에 온다.
     */
    const val DAYS_BEFORE = 0
    const val DAYS_AFTER = 30
    const val TOTAL_DAYS = DAYS_BEFORE + 1 + DAYS_AFTER
    const val TODAY_INDEX = DAYS_BEFORE

    /** 목록의 첫날 — 오늘의 [DAYS_BEFORE]일 전(= 오늘). */
    fun rangeStart(today: LocalDate): LocalDate = today.minusDays(DAYS_BEFORE.toLong())

    /** 목록의 마지막 날 — 오늘의 [DAYS_AFTER]일 후. */
    fun rangeEnd(today: LocalDate): LocalDate = today.plusDays(DAYS_AFTER.toLong())

    /** 목록의 [index] 번째 날 (0 = 오늘, [TODAY_INDEX] = 오늘). */
    fun dayAt(today: LocalDate, index: Int): LocalDate = rangeStart(today).plusDays(index.toLong())

    /** 구글 계정의 캘린더 계정 종류. */
    private const val ACCOUNT_TYPE_GOOGLE = "com.google"

    /** 삼성 캘린더 앱이 공휴일·법정기념일·절기와 세시풍속을 넣는 기기 안 계정. */
    private const val ACCOUNT_NAME_SAMSUNG_HOLIDAY = "local.samsungholiday"

    class DayData {
        var shift: String? = null
        val memos: MutableList<String> = mutableListOf()
        var holiday: Boolean = false

        /** 이미 담은 메모의 비교 키 — 띄어쓰기만 다른 같은 이름을 한 건으로 보기 위해(v1.0.9). */
        internal val memoKeys: MutableSet<String> = mutableSetOf()
    }

    private data class RawEvent(
        val title: String,
        val calendarId: Long,
        val startDay: LocalDate,
        val endDay: LocalDate
    )

    fun hasPermission(context: Context): Boolean =
        context.checkSelfPermission(Manifest.permission.READ_CALENDAR) == PackageManager.PERMISSION_GRANTED

    fun calendars(context: Context): List<CalendarInfo> {
        if (!hasPermission(context)) return emptyList()
        val projection = arrayOf(
            CalendarContract.Calendars._ID,
            CalendarContract.Calendars.CALENDAR_DISPLAY_NAME,
            CalendarContract.Calendars.ACCOUNT_NAME,
            CalendarContract.Calendars.ACCOUNT_TYPE,
            CalendarContract.Calendars.OWNER_ACCOUNT,
            CalendarContract.Calendars.IS_PRIMARY
        )
        val list = mutableListOf<CalendarInfo>()
        context.contentResolver.query(
            CalendarContract.Calendars.CONTENT_URI, projection, null, null, null
        )?.use { c ->
            fun idx(column: String): Int = c.getColumnIndex(column)
            fun str(column: String): String {
                val i = idx(column)
                return if (i >= 0) c.getString(i) ?: "" else ""
            }
            val primaryCol = idx(CalendarContract.Calendars.IS_PRIMARY)
            while (c.moveToNext()) {
                list.add(
                    CalendarInfo(
                        id = c.getLong(idx(CalendarContract.Calendars._ID)),
                        displayName = str(CalendarContract.Calendars.CALENDAR_DISPLAY_NAME),
                        accountName = str(CalendarContract.Calendars.ACCOUNT_NAME),
                        accountType = str(CalendarContract.Calendars.ACCOUNT_TYPE),
                        ownerAccount = str(CalendarContract.Calendars.OWNER_ACCOUNT),
                        primary = if (primaryCol >= 0) c.getInt(primaryCol) == 1 else null
                    )
                )
            }
        }
        return list.sortedWith(
            compareByDescending<CalendarInfo> { it.primary == true }
                .thenBy { it.displayName.lowercase() }
        )
    }

    /**
     * 설정 화면에 보여 줄 캘린더 — ① 구글 계정의 기본 캘린더 1개와
     * ② 삼성 공휴일 계정(`local.samsungholiday`)의 공휴일·법정기념일·절기와 세시풍속.
     *
     * 공개 저장소이므로 계정 이름(이메일 주소)을 코드에 넣지 않고, 기기의 `CalendarContract` 표준 속성만 본다.
     * 조건에 맞는 캘린더가 하나도 없는 기기(비구글·비삼성)에서는 목록이 비지 않도록 전체를 그대로 보여 준다.
     */
    fun visibleCalendars(context: Context): List<CalendarInfo> {
        val all = calendars(context)
        val wanted = all.filter { isWanted(it) }
        return if (wanted.isNotEmpty()) wanted else all
    }

    private fun isWanted(cal: CalendarInfo): Boolean = isSamsungHoliday(cal) || isGoogleDefault(cal)

    /** 기기에 조건에 맞는 캘린더가 있어 목록을 실제로 걸렀는지. (fallback 이면 false) */
    fun isListFiltered(context: Context): Boolean = calendars(context).any { isWanted(it) }

    private fun isSamsungHoliday(cal: CalendarInfo): Boolean =
        cal.accountName.equals(ACCOUNT_NAME_SAMSUNG_HOLIDAY, ignoreCase = true)

    /** 구글 계정의 기본 캘린더. 구독(그룹) 캘린더·기기 로컬 캘린더·다른 계정 캘린더는 뺀다. */
    private fun isGoogleDefault(cal: CalendarInfo): Boolean {
        if (!cal.accountType.equals(ACCOUNT_TYPE_GOOGLE, ignoreCase = true)) return false
        if (!cal.accountName.contains("@")) return false
        cal.primary?.let { return it }
        // IS_PRIMARY 열이 없는 기기 — 구독(그룹) 캘린더가 아니면 계정의 기본 캘린더로 본다.
        val owner = cal.ownerAccount
        return owner.isEmpty() || owner == cal.accountName || !owner.contains("@group.")
    }

    /**
     * 설정 화면 캘린더 선택 목록에 쓸 한글 라벨 (v1.0.6 1안).
     * - 구글 기본 캘린더: `구글 기본 캘린더 · {계정}`
     * - 삼성 공휴일 계정: `{표시명} · 삼성 캘린더`
     * - 그 밖: `{표시명} · {계정}` (표시명과 계정이 같으면 하나만)
     *
     * 계정 이름·종류는 기기 `CalendarContract` 에서 읽은 값만 쓰고 코드에 이메일을 넣지 않는다.
     */
    fun label(context: Context, cal: CalendarInfo): String = when {
        isGoogleDefault(cal) ->
            context.getString(R.string.cal_label_google_default, cal.accountName)
        isSamsungHoliday(cal) ->
            context.getString(R.string.cal_label_samsung, cal.displayName)
        cal.accountName.isEmpty() || cal.accountName == cal.displayName ->
            cal.displayName
        else ->
            context.getString(R.string.cal_label_account, cal.displayName, cal.accountName)
    }

    /** 한 번도 고른 적이 없을 때의 기본값 — 보여 주는 캘린더(구글 기본 + 삼성 공휴일 3종) 전부. */
    fun defaultCalendarIds(context: Context): Set<Long> {
        val visible = visibleCalendars(context)
        val wanted = visible.filter { isWanted(it) }.map { it.id }.toSet()
        if (wanted.isNotEmpty()) return wanted
        return visible.map { it.id }.toSet()
    }

    /**
     * 실제로 읽을 캘린더 id — 저장된 선택값에서 지금 보여 주지 않는 캘린더를 덜어 낸다.
     * (v1.0.4 이전에 저장된 id 나 목록에 없는 id 가 조회에 남지 않도록)
     */
    fun selectedCalendarIds(context: Context): Set<Long> {
        val visibleIds = visibleCalendars(context).map { it.id }.toSet()
        val stored = ShiftConfig.calendarIds(context) ?: return defaultCalendarIds(context)
        val kept = stored.filter { visibleIds.contains(it) }.toSet()
        if (kept.isNotEmpty() || stored.isEmpty()) return kept
        return defaultCalendarIds(context)
    }

    /** [from, to] 날짜를 날짜별로 묶어 돌려준다. (위젯 목록은 오늘 ~ 30일 후 31일치) */
    fun dayData(context: Context, from: LocalDate, to: LocalDate): Map<LocalDate, DayData> {
        val result = LinkedHashMap<LocalDate, DayData>()
        var d = from
        while (!d.isAfter(to)) {
            result[d] = DayData()
            d = d.plusDays(1)
        }
        // 앱에 내장한 공휴일 표(2000~2100년) — 삼성 `공휴일` 캘린더를 켜지 않아도
        // 빨간 날과 공휴일 이름이 나온다(v1.1.1). 권한이 없어도 이 표는 그대로 쓴다.
        applyBuiltInHolidays(context, result)

        if (!hasPermission(context)) return result

        val ids = selectedCalendarIds(context)
        if (ids.isEmpty()) return result

        val holidayIds = visibleCalendars(context)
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
                } else if (title.isNotEmpty() && cell.memoKeys.add(memoKey(title))) {
                    // 같은 날 여러 캘린더가 같은 기념일을 띄어쓰기만 다르게 넣는다
                    // (예: 공휴일 `어린이날` + 법정기념일 `어린이 날`). 먼저 나온 표기 하나만 남긴다.
                    cell.memos.add(title)
                }
                day = day.plusDays(1)
            }
        }
        return result
    }

    /** 메모 비교 키 — 앞의 `·` 와 공백(줄바꿈·탭·줄바꿈 없는 공백 포함)을 모두 뺀 글자(v1.1.1). */
    private val MEMO_SPACE = Regex("[\\s\\u00A0]+")

    private fun memoKey(text: String): String =
        text.replace(MEMO_SPACE, "").trimStart('·', '•', 'ㆍ')

    /**
     * 앱에 내장한 공휴일 표(`assets/holidays.json`, 2000~2100년 2,037건).
     * 처음 읽을 때 한 번만 파싱해 두고 다음부터는 그대로 쓴다.
     */
    @Volatile
    private var builtInTable: Map<String, String>? = null

    private fun builtInHolidays(context: Context): Map<String, String> {
        builtInTable?.let { return it }
        synchronized(this) {
            builtInTable?.let { return it }
            val loaded = try {
                context.assets.open("holidays.json").use { input ->
                    val text = input.readBytes().toString(Charsets.UTF_8)
                    val days = JSONObject(text).optJSONObject("days") ?: JSONObject()
                    val map = HashMap<String, String>(days.length() * 2)
                    val keys = days.keys()
                    while (keys.hasNext()) {
                        val key = keys.next()
                        map[key] = days.optString(key, "")
                    }
                    map
                }
            } catch (e: Exception) {
                // 표를 못 읽어도 캘린더만으로 그린다.
                emptyMap()
            }
            builtInTable = loaded
            return loaded
        }
    }

    /** 내장 공휴일 이름 — 그날이 공휴일이 아니면 null. */
    fun builtInHoliday(context: Context, day: LocalDate): String? =
        builtInHolidays(context)[day.toString()]

    /**
     * 내장 공휴일 표를 날짜별 결과에 채운다 — 공휴일 표시(빨간 날)와 공휴일 이름을 메모로 넣는다.
     * 캘린더 일정은 이 뒤에 읽으므로, 같은 이름(공백·앞의 `·` 만 다른)은 [memoKey] 로 걸러 1건만 남는다.
     */
    private fun applyBuiltInHolidays(context: Context, result: Map<LocalDate, DayData>) {
        val table = builtInHolidays(context)
        if (table.isEmpty()) return
        for ((day, cell) in result) {
            val name = table[day.toString()] ?: continue
            cell.holiday = true
            val title = name.trim()
            if (title.isNotEmpty() && cell.memoKeys.add(memoKey(title))) {
                cell.memos.add(title)
            }
        }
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
