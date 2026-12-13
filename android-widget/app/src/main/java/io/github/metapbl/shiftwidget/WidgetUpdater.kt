package io.github.metapbl.shiftwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.text.style.RelativeSizeSpan
import android.text.style.StyleSpan
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale

data class LeaveSummary(
    val hire: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val total: Int,
    val used: Int,
    val remaining: Int
)

/**
 * 2×3 위젯 한 장을 그린다 (v1.1.1).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 기준 30일 전 ~ 30일 후, 61일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 기본 위치는 오늘(인덱스 [CalendarRepo.TODAY_INDEX]) 이다.
 * - 한 행 높이는 위젯 높이에서 7행이 꼭 차도록 계산해 [ShiftWidgetService] 에 넘긴다(v1.1.1).
 * - 색은 모두 `@color`(res/values · res/values-night) 에서 읽어 시스템 라이트/다크 모드를 따른다.
 */
object WidgetUpdater {

    /** 한 행 높이를 계산할 때 목록이 쓰지 않는 부분 — 머리말 24 + 구분선 1 + 목록 위 여백 1 + 꼬리말 29 + 위아래 여백 14. */
    private const val CHROME_DP = 69f

    /** 한 화면에 보여 줄 날 수 — v1.0.9 의 7일 표와 같게 7행. */
    private const val VISIBLE_ROWS = 7f

    /** 행 높이 하한 — 1행(16sp) + 2행(11.5sp)이 잘리지 않고 들어가는 최소값. */
    private const val MIN_ROW_DP = 34f

    /** 위젯 높이를 알 수 없을 때(미리보기 등) 쓰는 행 높이. */
    private const val FALLBACK_ROW_DP = 35f

    /** 목록 데이터를 새로 읽은 뒤, 위치를 다시 잡기까지 기다리는 시간(ms). */
    private const val SCROLL_SETTLE_MS = 350L

    /** [ShiftWidgetService] 에 한 행 높이(dp)를 넘기는 키. */
    const val EXTRA_ROW_HEIGHT_DP = "row_height_dp"

    /** 푸터의 마지막 갱신 시각 ("HH:mm 기준"). */
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** hdrLeave 기본 글자(10.5sp)에 대한 숫자(13.5sp)의 배율. */
    private const val LEAVE_NUM_SCALE = 13.5f / 10.5f

    /**
     * 위젯 전부를 다시 그린다.
     * - [spinning] 이 true 면 `↻` 회전 중이라 목록(어댑터·스크롤 위치)은 건드리지 않는다.
     * - [notifyRows] 가 true 면 목록 데이터를 먼저 새로 읽게 한 뒤 그린다. 데이터가 새로 들어온
     *   직후([ShiftWidgetFactory.onDataSetChanged]) 한 번 더 그려 오늘 위치를 확실히 잡는다.
     */
    fun updateAll(context: Context, spinning: Boolean = false, notifyRows: Boolean = true) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ShiftWidgetProvider::class.java))
        for (id in ids) {
            try {
                if (!spinning && notifyRows) {
                    // 데이터를 먼저 다시 읽게 하고(빈 목록에서는 스크롤 위치를 잡지 못한다),
                    // 그다음 setScrollPosition(오늘) 까지 담아 다시 그린다.
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widgetList)
                }
                manager.updateAppWidget(id, build(context, id, spinning))
            } catch (e: Exception) {
                // 위젯 하나가 실패해도 나머지는 그린다.
            }
        }
    }

    /**
     * 목록 데이터가 새로 읽힌 뒤 잠시 기다렸다가 한 번 더 그려, 오늘(인덱스 [CalendarRepo.TODAY_INDEX])이
     * 목록 1번에 오도록 스크롤 위치를 확실히 잡는다(v1.1.1).
     * 어댑터가 데이터를 채우기 전에는 `setScrollPosition` 이 먹지 않기 때문에, 데이터를 읽는 쪽
     * ([ShiftWidgetFactory])에서 이 함수를 불러 타이밍을 맞춘다.
     */
    fun scheduleScrollToToday(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        val app = context.applicationContext
        Handler(Looper.getMainLooper()).postDelayed(
            {
                try {
                    // 목록 데이터는 그대로 두고 위치만 다시 잡는다(다시 읽게 하면 그 사이에 또 흔들린다).
                    updateAll(app, spinning = false, notifyRows = false)
                } catch (e: Exception) {
                }
            },
            SCROLL_SETTLE_MS
        )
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
                else leaveHeader(context, summary.remaining)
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
            // 61일 중 오늘(인덱스 30)이 1번(맨 위)에 오도록 스크롤 위치를 잡는다.
            // RemoteViews.setScrollPosition 은 Android 12(API 31)부터 있어, 그 전 기기에서는
            // 목록이 맨 위(30일 전)에서 시작한다.
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                views.setScrollPosition(R.id.widgetList, CalendarRepo.TODAY_INDEX)
            }
        }

        return views
    }

    /**
     * 위젯 목록을 채우는 [ShiftWidgetService] 연결.
     * 행 높이가 바뀌면(위젯 크기 변경) 어댑터도 새로 만들어야 하므로, 높이를 data URI 에 넣어
     * 인텐트가 달라지게 한다(같은 인텐트면 기존 어댑터가 그대로 쓰인다).
     */
    private fun listIntent(context: Context, appWidgetId: Int): Intent {
        val rowDp = rowHeightDp(context, appWidgetId)
        val key = String.format(Locale.US, "%.2f", rowDp)
        return Intent(context, ShiftWidgetService::class.java)
            .setData(Uri.parse("shiftwidget://list/$key"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(EXTRA_ROW_HEIGHT_DP, rowDp)
    }

    /**
     * 한 행 높이(dp) — 위젯 높이에서 [CHROME_DP] 를 뺀 목록 영역을 [VISIBLE_ROWS](7) 로 나눈다.
     * 위젯 높이는 런처가 알려 주는 값([AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT])을 쓴다.
     */
    fun rowHeightDp(context: Context, appWidgetId: Int): Float {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp <= 0) return FALLBACK_ROW_DP
        val listDp = heightDp - CHROME_DP
        if (listDp < MIN_ROW_DP * VISIBLE_ROWS) return MIN_ROW_DP
        return listDp / VISIBLE_ROWS
    }

    private fun widgetHeightDp(context: Context, appWidgetId: Int): Int {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return 0
        return try {
            AppWidgetManager.getInstance(context)
                .getAppWidgetOptions(appWidgetId)
                .getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
        } catch (e: Exception) {
            0
        }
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
    private fun leaveHeader(context: Context, remaining: Int): CharSequence {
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
            ForegroundColorSpan(context.getColor(R.color.leave_num)),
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
