package io.github.metapbl.shiftwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.os.Build
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.view.View
import android.widget.RemoteViews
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
 * 2×3 위젯 한 장을 그린다 (v1.1.0).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 기준 30일 전 ~ 30일 후, 61일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 기본 위치는 오늘(인덱스 [CalendarRepo.TODAY_INDEX]) 이다.
 */
object WidgetUpdater {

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
                manager.updateAppWidget(id, build(context, id, spinning))
                if (!spinning) {
                    // 목록 데이터를 새로 읽어 다시 그리게 한다(날짜가 바뀌었거나 새로고침을 누른 경우).
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widgetList)
                }
            } catch (e: Exception) {
                // 위젯 하나가 실패해도 나머지는 그린다.
            }
        }
    }

    /**
     * [spinning] 이 true 면 새로고침 아이콘(○↻)을 감추고 같은 자리에 회전 아이콘을 보여 준다.
     * (새로고침을 누른 직후 650ms 동안) 이때는 목록을 건드리지 않아, 회전하는 동안 보던 자리가 그대로 남는다.
     */
    fun build(
        context: Context,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
        spinning: Boolean = false
    ): RemoteViews {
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

        if (!spinning) {
            views.setRemoteAdapter(R.id.widgetList, listIntent(context, appWidgetId))
            // 61일 중 오늘(인덱스 30)이 처음 보이도록 스크롤 위치를 잡는다.
            // RemoteViews.setScrollPosition 은 Android 12(API 31)부터 있어, 그 전 기기에서는
            // 목록이 맨 위(30일 전)에서 시작한다.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setScrollPosition(R.id.widgetList, CalendarRepo.TODAY_INDEX)
            }
        }

        return views
    }

    /** 위젯 목록을 채우는 [ShiftWidgetService] 연결. */
    private fun listIntent(context: Context, appWidgetId: Int): Intent =
        Intent(context, ShiftWidgetService::class.java)
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)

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
