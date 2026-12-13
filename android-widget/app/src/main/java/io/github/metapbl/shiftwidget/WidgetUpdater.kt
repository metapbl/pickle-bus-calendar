package io.github.metapbl.shiftwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter

data class LeaveSummary(
    val hire: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val total: Int,
    val used: Int,
    val remaining: Int
)

/**
 * 2×3 위젯 한 장을 그린다. 오늘부터 7일을 같은 높이의 두 줄(근무 / 메모)로 보여 준다.
 */
object WidgetUpdater {

    private const val DAYS = 7

    private val ROW_IDS = intArrayOf(
        R.id.row0, R.id.row1, R.id.row2, R.id.row3, R.id.row4, R.id.row5, R.id.row6
    )
    private val LINE_IDS = intArrayOf(
        R.id.tline0, R.id.tline1, R.id.tline2, R.id.tline3,
        R.id.tline4, R.id.tline5, R.id.tline6
    )
    private val NUM_IDS = intArrayOf(
        R.id.dnum0, R.id.dnum1, R.id.dnum2, R.id.dnum3,
        R.id.dnum4, R.id.dnum5, R.id.dnum6
    )
    private val DOW_IDS = intArrayOf(
        R.id.ddow0, R.id.ddow1, R.id.ddow2, R.id.ddow3,
        R.id.ddow4, R.id.ddow5, R.id.ddow6
    )
    private val BAR_IDS = intArrayOf(
        R.id.bar0, R.id.bar1, R.id.bar2, R.id.bar3,
        R.id.bar4, R.id.bar5, R.id.bar6
    )
    private val WK_IDS = intArrayOf(
        R.id.wk0, R.id.wk1, R.id.wk2, R.id.wk3, R.id.wk4, R.id.wk5, R.id.wk6
    )
    private val MEMO_IDS = intArrayOf(
        R.id.mm0, R.id.mm1, R.id.mm2, R.id.mm3, R.id.mm4, R.id.mm5, R.id.mm6
    )

    private val DOW = arrayOf("일", "월", "화", "수", "목", "금", "토")

    private val COLOR_DAY = Color.parseColor("#E6EDF5")
    private val COLOR_SUN = Color.parseColor("#FF6B78")
    private val COLOR_SAT = Color.parseColor("#4D8EFF")
    private val COLOR_TODAY = Color.parseColor("#F2F6FA")
    private val COLOR_MEMO = Color.parseColor("#8B98A8")
    private val COLOR_LEAVE_NUM = Color.parseColor("#DCE4EC")

    /** 푸터의 마지막 갱신 시각 ("HH:mm 기준"). */
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** hdrLeave 기본 글자(10.5sp)에 대한 숫자(13.5sp)의 배율. */
    private const val LEAVE_NUM_SCALE = 13.5f / 10.5f

    fun updateAll(context: Context, spinning: Boolean = false) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ShiftWidgetProvider::class.java))
        for (id in ids) {
            try {
                manager.updateAppWidget(id, build(context, spinning))
            } catch (e: Exception) {
                // 위젯 하나가 실패해도 나머지는 그린다.
            }
        }
    }

    /**
     * [spinning] 이 true 면 새로고침 아이콘(○↻)을 감추고 같은 자리에 회전 아이콘을 보여 준다.
     * (새로고침을 누른 직후 650ms 동안) */
    fun build(context: Context, spinning: Boolean = false): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_shift)
        val today = LocalDate.now()
        val hasPermission = CalendarRepo.hasPermission(context)
        val hire = ShiftConfig.hireDate(context)

        views.setTextViewText(R.id.hdrMonth, "${today.monthValue}월")

        val header: CharSequence = when {
            hire == null -> context.getString(R.string.widget_hire_unset)
            !hasPermission -> context.getString(R.string.widget_need_permission)
            else -> {
                val summary = leaveSummary(context)
                if (summary == null) context.getString(R.string.widget_hire_unset)
                else leaveHeader(summary.remaining)
            }
        }
        views.setTextViewText(R.id.hdrLeave, header)
        views.setTextViewText(
            R.id.ftrUpdated,
            context.getString(R.string.widget_updated_at, LocalTime.now().format(TIME_FORMAT))
        )
        views.setOnClickPendingIntent(R.id.hdrRefresh, refreshIntent(context))
        views.setOnClickPendingIntent(R.id.hdrRefreshSpin, refreshIntent(context))
        views.setOnClickPendingIntent(R.id.hdrSettings, openAppIntent(context, SETTINGS_REQUEST))
        views.setOnClickPendingIntent(R.id.hdrLeave, openAppIntent(context, LEAVE_REQUEST))
        views.setViewVisibility(R.id.hdrRefresh, if (spinning) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.hdrRefreshSpin, if (spinning) View.VISIBLE else View.GONE)

        val data = if (hasPermission) {
            CalendarRepo.dayData(context, today, today.plusDays((DAYS - 1).toLong()))
        } else {
            emptyMap()
        }

        for (i in 0 until DAYS) {
            val day = today.plusDays(i.toLong())
            val cell = data[day]
            val isToday = i == 0
            val shift = cell?.shift
            val colorInt = ShiftCatalog.colorInt(shift)
            val dateColor = when {
                isToday -> COLOR_TODAY
                cell?.holiday == true || day.dayOfWeek == DayOfWeek.SUNDAY -> COLOR_SUN
                day.dayOfWeek == DayOfWeek.SATURDAY -> COLOR_SAT
                else -> COLOR_DAY
            }

            val number = if (day.dayOfMonth == 1) "${day.monthValue}.1" else day.dayOfMonth.toString()
            views.setTextViewText(NUM_IDS[i], number)
            views.setTextColor(NUM_IDS[i], dateColor)
            views.setTextViewText(DOW_IDS[i], "(${DOW[day.dayOfWeek.value % 7]})")
            views.setTextColor(DOW_IDS[i], dateColor)

            views.setViewVisibility(BAR_IDS[i], if (colorInt != null) View.VISIBLE else View.INVISIBLE)
            if (colorInt != null) {
                views.setInt(BAR_IDS[i], "setBackgroundColor", colorInt)
            }
            views.setTextViewText(WK_IDS[i], shift?.let { ShiftCatalog.displayName(it) } ?: "")
            views.setTextColor(WK_IDS[i], ShiftCatalog.textColor(shift))

            val memos = cell?.memos ?: emptyList()
            views.setTextViewText(
                MEMO_IDS[i],
                if (memos.isEmpty()) "" else "· " + memos.joinToString(" · ")
            )
            views.setTextColor(MEMO_IDS[i], COLOR_MEMO)

            views.setInt(
                ROW_IDS[i],
                "setBackgroundResource",
                if (isToday) R.drawable.bg_row_today else R.drawable.bg_row_plain
            )
            views.setViewVisibility(LINE_IDS[i], if (isToday) View.VISIBLE else View.INVISIBLE)
        }

        return views
    }

    /** 현재 연차 주기의 부여·사용·잔여. 입사일이 없으면 null. */
    fun leaveSummary(context: Context): LeaveSummary? {
        val hire = ShiftConfig.hireDate(context) ?: return null
        val periodYear = LeaveCalc.periodYearFor(hire, LocalDate.now())
        val range = LeaveCalc.periodRange(hire, periodYear)
        val total = LeaveCalc.totalLeave(hire, periodYear)
        var used = 0
        if (CalendarRepo.hasPermission(context)) {
            used = CalendarRepo.dayData(context, range.first, range.second)
                .values
                .count { LeaveCalc.isLeaveShift(it.shift) }
        }
        return LeaveSummary(hire, range.first, range.second, total, used, total - used)
    }

    /**
     * "잔여 연차 9일" — 앞의 글자와 '일'은 hdrLeave 기본 크기(10.5sp) 그대로 두고
     * 숫자만 13.5sp(기본의 13.5/10.5배)로 키워 굵고 밝게 보여 준다.
     */
    private fun leaveHeader(remaining: Int): CharSequence {
        val label = "잔여 연차 "
        val number = remaining.toString()
        val text = "$label${number}일"
        val start = label.length
        val end = start + number.length
        val span = SpannableString(text)
        span.setSpan(
            RelativeSizeSpan(LEAVE_NUM_SCALE),
            start,
            end,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        span.setSpan(StyleSpan(Typeface.BOLD), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
        span.setSpan(
            ForegroundColorSpan(COLOR_LEAVE_NUM),
            start,
            end,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        return span
    }

    private fun refreshIntent(context: Context): PendingIntent {
        val intent = Intent(context, ShiftWidgetProvider::class.java)
            .setAction(ShiftWidgetProvider.ACTION_REFRESH)
        return PendingIntent.getBroadcast(
            context,
            100,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 설정 화면 열기 — 누르는 자리마다 요청 코드를 달리해 PendingIntent 가 하나로 뭉치지 않게 한다. */
    private fun openAppIntent(context: Context, requestCode: Int): PendingIntent {
        val intent = Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        return PendingIntent.getActivity(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 설정 화면을 여는 PendingIntent 요청 코드. */
    private const val SETTINGS_REQUEST = 101
    private const val LEAVE_REQUEST = 102
}
