package io.github.metapbl.shiftwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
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
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.floor

data class LeaveSummary(
    val hire: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val total: Int,
    val used: Int,
    val remaining: Int
)

/**
 * 2×3 위젯 한 장을 그린다 (v1.1.2).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 기준 30일 전 ~ 30일 후, 61일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 기본 위치는 오늘(인덱스 [CalendarRepo.TODAY_INDEX]) 이다.
 * - 한 행 높이는 위젯 높이에서 7행이 꼭 차도록 계산해 [ShiftWidgetService] 에 넘긴다(v1.1.1).
 * - 색은 모두 `@color`(res/values · res/values-night) 에서 읽어 시스템 라이트/다크 모드를 따른다.
 *
 * v1.1.2 — 오늘 위치를 다시 잡는 일은 **`setScrollPosition` 만 담은 부분 갱신**([applyScrollToToday])으로 한다.
 * `setRemoteAdapter` 가 들어간 `updateAppWidget` 을 목록 데이터를 읽는 쪽에서 다시 부르면 삼성 One UI 런처가
 * `onDataSetChanged()` 를 다시 실행해 **무한 새로고침 루프**가 돌았다(v1.1.1). 지금은 목록을 다시 만들지 않으므로
 * 몇 번을 다시 잡아도 루프가 생길 수 없다.
 *
 * v1.1.3 — v1.1.2 는 갱신 직후 고정 350ms 뒤에 위치를 잡았는데, 첫 로드에서 `CalendarContract` 조회가 그보다 늦게 끝나거나
 * `ListView` 가 61행을 바인딩하기 전에 실행되면 **맨 위(30일 전, 인덱스 0)** 로 돌아갔다.
 * 이제는 [markScrollToToday] 로 '오늘로 잡아야 한다'만 표시해 두고, 목록 데이터 로드가 **완전히 끝난 뒤**
 * [ShiftWidgetFactory.onDataSetChanged] 가 [consumeScrollToToday] 로 한 번 소비해 [scheduleScrollOnly] 를 부른다.
 * 부분 갱신에는 `setRemoteAdapter` 가 없으므로 `onDataSetChanged()` 가 다시 불리지 않는다 → 루프 불가.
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

    /**
     * 목록 데이터 로드가 끝난 뒤 위치를 잡는 지연 시간들(ms) — 1차는 곧바로, 2차는 행 바인딩이 늦는 기기를 위해.
     * 두 번이 전부이고 스스로를 다시 예약하지 않는다.
     */
    private val SCROLL_DELAYS_MS = longArrayOf(150L, 500L)

    /** 오늘 위치만 다시 잡는 일(부분 갱신)을 예약하는 핸들러 — 위젯마다 위 지연 시간만큼만 대기한다. */
    private val scrollHandler = Handler(Looper.getMainLooper())

    /** 위젯 id → 아직 실행되지 않은 스크롤 예약들. */
    private val pendingScrolls = ConcurrentHashMap<Int, List<Runnable>>()

    /**
     * 오늘 위치로 한 번 잡아야 하는 위젯 id — [updateAll] 이 표시하고, 목록 데이터 로드가 끝난 뒤
     * [consumeScrollToToday] 가 **한 번만** 꺼낸다(v1.1.3).
     */
    private val pendingTodayScrollIds = ConcurrentHashMap.newKeySet<Int>()

    /** [ShiftWidgetService] 에 한 행 높이(dp)를 넘기는 키. */
    const val EXTRA_ROW_HEIGHT_DP = "row_height_dp"

    /** 푸터의 마지막 갱신 시각 ("HH:mm 기준"). */
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** hdrLeave 기본 글자(10.5sp)에 대한 숫자(13.5sp)의 배율. */
    private const val LEAVE_NUM_SCALE = 13.5f / 10.5f

    /**
     * 위젯 전부를 다시 그린다.
     * - [spinning] 이 true 면 `↻` 회전 중이라 목록(어댑터·스크롤 위치)은 건드리지 않는다.
     * - 회전 중이 아니면 `setRemoteAdapter` + `setScrollPosition(오늘)` 을 한 번에 담아 그리고,
     *   [markScrollToToday] 로 '오늘로 잡아야 한다'를 표시한 뒤 목록 데이터를 새로 읽게 한다([notifyAppWidgetViewDataChanged]).
     *   실제 위치 이동은 데이터 로드가 끝난 뒤 [ShiftWidgetFactory.onDataSetChanged] 가 [scheduleScrollOnly] 로 예약한다(v1.1.3).
     * - 이 함수는 목록을 읽는 쪽([ShiftWidgetFactory.onDataSetChanged])에서 **불리지 않는다** — 그래서 무한 루프가 없다(v1.1.2).
     */
    fun updateAll(context: Context, spinning: Boolean = false) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ShiftWidgetProvider::class.java))
        for (id in ids) {
            try {
                if (!spinning) {
                    // 그리기 전에 표시해 둔다 — 런처가 그리는 즉시 목록을 요청해도 표시가 먼저 있다(v1.1.3).
                    markScrollToToday(id)
                }
                manager.updateAppWidget(id, build(context, id, spinning))
                if (!spinning) {
                    // 머리말·꼬리말·목록 연결을 그린 뒤 목록 데이터만 새로 읽게 한다(v1.1.0 과 같은 순서).
                    // 목록을 읽는 쪽은 이 알림을 받고 데이터만 다시 읽는다 → 여기서 또 그리지 않는다.
                    manager.notifyAppWidgetViewDataChanged(id, R.id.widgetList)
                }
            } catch (e: Exception) {
                // 위젯 하나가 실패해도 나머지는 그린다.
            }
        }
    }

    /** 다음 목록 로드가 끝나면 오늘 위치로 한 번 잡아야 한다고 표시한다(v1.1.3). */
    fun markScrollToToday(appWidgetId: Int) {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        pendingTodayScrollIds.add(appWidgetId)
    }

    /** 표시를 **한 번만** 꺼낸다 — 먼저 꺼낸 쪽만 위치를 잡는다(v1.1.3). */
    fun consumeScrollToToday(appWidgetId: Int): Boolean =
        appWidgetId != AppWidgetManager.INVALID_APPWIDGET_ID && pendingTodayScrollIds.remove(appWidgetId)

    /**
     * 목록 데이터 로드가 **끝난 뒤**에만 부른다([ShiftWidgetFactory.onDataSetChanged] 가 [consumeScrollToToday] 로 확인한 뒤).
     * 오늘(인덱스 [CalendarRepo.TODAY_INDEX])이 목록 1번에 오도록 스크롤 위치만 다시 잡는 부분 갱신을
     * [SCROLL_DELAYS_MS] 만큼 예약한다(v1.1.3).
     *
     * 이 갱신에는 `setRemoteAdapter` 가 없어서 런처가 `onDataSetChanged()` 를 다시 부를 일이 없고,
     * 예약은 위젯마다 [SCROLL_DELAYS_MS] 의 횟수뿐이며 스스로를 다시 예약하지 않는다 → 무한 루프 불가.
     */
    fun scheduleScrollOnly(context: Context, appWidgetId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val app = context.applicationContext
        // 같은 위젯에 남아 있는 예약은 걷어 내고 새로 건다.
        pendingScrolls.remove(appWidgetId)?.forEach { scrollHandler.removeCallbacks(it) }
        val runnables = ArrayList<Runnable>(SCROLL_DELAYS_MS.size)
        for (delay in SCROLL_DELAYS_MS) {
            val runnable = Runnable { applyScrollToToday(app, appWidgetId) }
            runnables.add(runnable)
            scrollHandler.postDelayed(runnable, delay)
        }
        pendingScrolls[appWidgetId] = runnables
    }

    /**
     * `setScrollPosition`(오늘) **만** 담은 `RemoteViews` 로 부분 갱신한다.
     * `setRemoteAdapter` 를 넣지 않았으므로 목록(어댑터)은 그대로 두고 위치만 바뀐다 —
     * [ShiftWidgetFactory.onDataSetChanged] 가 다시 불리지 않아 루프가 생기지 않는다.
     * 부분 갱신을 받지 않는 런처에서는 조용히 넘어간다(다음 갱신에서 다시 시도한다).
     */
    private fun applyScrollToToday(context: Context, appWidgetId: Int) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S) return
        try {
            val views = RemoteViews(context.packageName, R.layout.widget_shift)
            views.setScrollPosition(R.id.widgetList, CalendarRepo.TODAY_INDEX)
            AppWidgetManager.getInstance(context).partiallyUpdateAppWidget(appWidgetId, views)
        } catch (e: Exception) {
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
     * 위젯 id 도 함께 넣어, 크기가 같은 위젯 두 장이 같은 어댑터(공장)를 나눠 쓰지 않게 한다 —
     * 그래야 오늘 위치 복귀 예약이 각 위젯에 제대로 걸린다(v1.1.3).
     */
    private fun listIntent(context: Context, appWidgetId: Int): Intent {
        val rowDp = rowHeightDp(context, appWidgetId)
        val key = String.format(Locale.US, "%.2f", rowDp)
        return Intent(context, ShiftWidgetService::class.java)
            .setData(Uri.parse("shiftwidget://list/$appWidgetId/$key"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(EXTRA_ROW_HEIGHT_DP, rowDp)
    }

    /**
     * 한 행 높이(dp) — 위젯 높이에서 [CHROME_DP] 를 뺀 목록 영역을 [VISIBLE_ROWS](7) 로 나눈다.
     * 위젯 높이는 런처가 알려 주는 값([widgetHeightDp])을 쓴다.
     * 소수점 아래는 버린다 — 7 × 행 높이가 목록 영역을 넘어 8번째 행이 반쯤 걸치는 일을 막는다(v1.1.3).
     */
    fun rowHeightDp(context: Context, appWidgetId: Int): Float {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp <= 0) return FALLBACK_ROW_DP
        val listDp = heightDp - CHROME_DP
        if (listDp < MIN_ROW_DP * VISIBLE_ROWS) return MIN_ROW_DP
        return floor(listDp / VISIBLE_ROWS).coerceAtLeast(MIN_ROW_DP)
    }

    /**
     * 위젯의 실제 높이(dp) (v1.1.3).
     *
     * 삼성 One UI 세로 홈 화면에서 [AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT] 는 실제로 그려지는 높이보다
     * 작게(최소 칸 기준) 오고, 실제 높이는 [AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT] 에 가깝다.
     * MIN_HEIGHT 로 나누면 행 높이가 작아져 목록 영역에 8행이 들어가 버리므로(2×3 인데 7행 아래 8번째 행이 걸침),
     * **세로 모드에서는 MAX_HEIGHT 를, 가로 모드에서는 MIN_HEIGHT 를** 쓴다. 한쪽이 0 이면 다른 쪽을 쓴다.
     */
    private fun widgetHeightDp(context: Context, appWidgetId: Int): Int {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return 0
        return try {
            val options = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId)
            val minH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)
            val maxH = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)
            val portrait =
                context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
            // 세로면 MAX_HEIGHT, 가로면 MIN_HEIGHT. 고른 쪽이 0 이면 다른 쪽을 쓴다.
            val primary = if (portrait) maxH else minH
            val fallback = if (portrait) minH else maxH
            if (primary > 0) primary else fallback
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
