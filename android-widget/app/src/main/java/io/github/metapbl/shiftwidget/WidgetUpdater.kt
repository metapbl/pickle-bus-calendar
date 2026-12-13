package io.github.metapbl.shiftwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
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
import java.util.concurrent.atomic.AtomicInteger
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
 * 2×3 위젯 한 장을 그린다 (v1.1.5).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 ~ 30일 후, 31일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 첫 행(인덱스 [CalendarRepo.TODAY_INDEX] = 0)이 **오늘**이다. 삼성 One UI 런처는 목록(`ListView`)을
 *   늘 인덱스 0 에서 열기 때문에, 오늘이 0번이면 **지연 스크롤 보정 없이도 항상 오늘이 1번**에 온다.
 * - 한 행 높이는 위젯 높이에서 7행이 꼭 차도록 계산해 [ShiftWidgetService] 에 넘긴다(v1.1.1).
 * - 색은 모두 `@color`(res/values · res/values-night) 에서 읽어 시스템 라이트/다크 모드를 따른다.
 *
 * v1.1.9 — 목록에 날짜 사이 구분선(`@color/divider` 1dp)을 넣었다. 구분선 6개분 6dp 를 행 높이 계산에서
 * 함께 빼([ROW_DIVIDERS_DP]) 7행이 그대로 한 화면에 차고, 메모 위 여백은 2dp → 3dp([R.layout.item_widget_day]).
 *
 * v1.1.5 — 머리말 제목을 `{M}월` 에서 고정 **`근무표`** 로 바꿨다. 달은 목록 1번(오늘)의
 * `12.13(일)` 과 달이 바뀌는 날의 `1.1(금)` 이 알려 준다(월 표기는 [WidgetRow] 담당).
 *
 * v1.1.4 — 오늘이 인덱스 0 이 되면서 v1.1.2·v1.1.3 의 지연 스크롤 장치(`markScrollToToday` ·
 * `consumeScrollToToday` · `scheduleScrollOnly` · `partiallyUpdateAppWidget`)를 모두 걷어 냈다.
 * 런처가 주는 기본 위치가 곧 오늘이라 보정할 것이 없고, 목록을 그리는 모든 경로에
 * `setScrollPosition(0)` 만 담아 둔다. `↻` 는 목록 인텐트 data URI 에 [refreshNonce] 를 붙여
 * 런처가 기존 어댑터의 스크롤 위치를 물려받지 않고 **0번(오늘)에서 새로** 시작하게 한다.
 * 30분·자정 갱신에서는 nonce 를 올리지 않아 어댑터를 다시 만들지 않는다(불필요한 깜빡임 없음).
 */
object WidgetUpdater {

    /** 한 행 높이를 계산할 때 목록이 쓰지 않는 부분 — 머리말 24 + 구분선 1 + 목록 위 여백 1 + 꼬리말 29 + 위아래 여백 14. */
    private const val CHROME_DP = 69f

    /**
     * 행 사이 구분선이 차지하는 높이(v1.1.9) — `ListView` 의 `dividerHeight` 1dp × (7행 − 1) = 6dp.
     * 구분선은 행 사이라 7행에 모자라 6개다. 목록 영역에서 이 6dp 를 **먼저** 빼고 7로 나눠야
     * 일곱 번째 행 아래로 여덟 번째 행이 반쯤 걸치거나 7행이 잘리지 않는다.
     */
    private const val ROW_DIVIDERS_DP = 6f

    /** 한 화면에 보여 줄 날 수 — v1.0.9 의 7일 표와 같게 7행. */
    private const val VISIBLE_ROWS = 7f

    /**
     * 행 높이 하한 — 1행(16sp) + 메모 위 3dp + 2행 14dp(≈35.75dp)가 잘리지 않고 들어가는 최소값.
     * v1.1.9 — 메모 위 여백이 3dp 가 되면서 34dp → 36dp(35.75 의 올림)로 올렸다.
     */
    private const val MIN_ROW_DP = 36f

    /** 위젯 높이를 알 수 없을 때(미리보기 등) 쓰는 행 높이. v1.1.9 — 메모 위 3dp 여백만큼 35dp → 36dp. */
    private const val FALLBACK_ROW_DP = 36f

    /**
     * `↻` 로 목록을 새로 시작할 때만 올리는 값(v1.1.4).
     * 목록 인텐트의 data URI 에 들어가서, 값이 바뀌면 런처가 **같은 어댑터를 재사용하지 않고**
     * 새 공장(RemoteViewsFactory)을 만들어 목록을 **인덱스 0(오늘)에서** 다시 시작한다.
     * 30분·자정 갱신에서는 올리지 않으므로 그때는 어댑터가 그대로다(깜빡임 없음).
     */
    private val refreshNonce = AtomicInteger(0)

    /** [ShiftWidgetService] 에 한 행 높이(dp)를 넘기는 키. */
    const val EXTRA_ROW_HEIGHT_DP = "row_height_dp"

    /** 푸터의 마지막 갱신 시각 ("HH:mm 기준"). */
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** hdrLeave 기본 글자(10.5sp)에 대한 숫자(13.5sp)의 배율. */
    private const val LEAVE_NUM_SCALE = 13.5f / 10.5f

    /**
     * 위젯 전부를 다시 그린다.
     * - [spinning] 이 true 면 `↻` 회전 중이라 목록(어댑터·스크롤 위치)은 건드리지 않는다.
     * - [resetScroll] 이 true 면(= `↻` 가 끝나 실제 데이터로 다시 그릴 때) [refreshNonce] 를 올려,
     *   목록 인텐트가 달라져 런처가 목록을 **0번(오늘)에서 새로** 시작한다(v1.1.4).
     * - 회전 중이 아니면 `setRemoteAdapter` + `setScrollPosition(0)` 을 담아 그리고 목록 데이터를 새로 읽게 한다.
     *   오늘이 인덱스 0 이라 지연 스크롤 보정은 하지 않는다(v1.1.4).
     */
    fun updateAll(
        context: Context,
        spinning: Boolean = false,
        resetScroll: Boolean = false
    ) {
        val manager = AppWidgetManager.getInstance(context)
        val ids = manager.getAppWidgetIds(ComponentName(context, ShiftWidgetProvider::class.java))
        val nonce = if (resetScroll) refreshNonce.incrementAndGet() else refreshNonce.get()
        for (id in ids) {
            try {
                manager.updateAppWidget(id, build(context, id, spinning, nonce))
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

    /**
     * [spinning] 이 true 면 새로고침 아이콘(○↻)을 감추고 같은 자리에 회전 아이콘을 보여 준다.
     * (새로고침을 누른 직후 650ms 동안) 이때는 목록을 건드리지 않아, 회전하는 동안 보던 자리가 그대로 남는다.
     */
    fun build(
        context: Context,
        appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
        spinning: Boolean = false,
        nonce: Int = refreshNonce.get()
    ): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_shift)
        val hasPermission = CalendarRepo.hasPermission(context)
        val hire = ShiftConfig.hireDate(context)

        // v1.1.5 — 머리말은 달 대신 고정 제목 `근무표`. 달은 목록 1번(오늘 `12.13(일)`)과 1일 행이 보여 준다.
        views.setTextViewText(R.id.hdrMonth, context.getString(R.string.widget_title))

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
            views.setRemoteAdapter(R.id.widgetList, listIntent(context, appWidgetId, nonce))
            // 오늘(인덱스 0)이 목록 1번이다. 인덱스 0 은 ListView 의 기본 위치라 보정이 필요 없지만,
            // 런처가 이전 스크롤 위치를 되살리는 경우에도 늘 오늘로 오도록 한 번 더 잡아 둔다(v1.1.4).
            // RemoteViews.setScrollPosition 은 Android 12(API 31)부터 있다.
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
     * 위젯 id 도 함께 넣어, 크기가 같은 위젯 두 장이 같은 어댑터(공장)를 나눠 쓰지 않게 한다(v1.1.3).
     * [nonce] 는 `↻` 때만 바뀐다 — 그때는 런처가 목록을 0번(오늘)에서 새로 시작한다(v1.1.4).
     */
    private fun listIntent(context: Context, appWidgetId: Int, nonce: Int): Intent {
        val rowDp = rowHeightDp(context, appWidgetId)
        val key = String.format(Locale.US, "%.2f", rowDp)
        return Intent(context, ShiftWidgetService::class.java)
            .setData(Uri.parse("shiftwidget://list/$appWidgetId/$key/$nonce"))
            .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, appWidgetId)
            .putExtra(EXTRA_ROW_HEIGHT_DP, rowDp)
    }

    /**
     * 한 행 높이(dp) — 위젯 높이에서 [CHROME_DP] 와 행 사이 구분선 6dp([ROW_DIVIDERS_DP])를 뺀 목록 영역을
     * [VISIBLE_ROWS](7) 로 나눈다(v1.1.9).
     * 위젯 높이는 런처가 알려 주는 값([widgetHeightDp])을 쓴다.
     * 소수점 아래는 버린다 — 7 × 행 높이 + 구분선 6dp 가 목록 영역을 넘어 8번째 행이 반쯤 걸치는 일을 막는다(v1.1.3).
     * v1.1.9 — 목록에 1dp 구분선이 생겨, 6dp 를 함께 빼지 않으면 7행이 다 들어가지 못한다.
     */
    fun rowHeightDp(context: Context, appWidgetId: Int): Float {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp <= 0) return FALLBACK_ROW_DP
        val listDp = heightDp - CHROME_DP - ROW_DIVIDERS_DP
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
