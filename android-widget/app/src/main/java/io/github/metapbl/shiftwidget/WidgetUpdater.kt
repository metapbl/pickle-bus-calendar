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
 * 위젯 한 장을 그린다 (v1.2.1).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 ~ 60일 후, 61일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 첫 행(인덱스 [CalendarRepo.TODAY_INDEX] = 0)이 **오늘**이다. 삼성 One UI 런처는 목록(`ListView`)을
 *   늘 인덱스 0 에서 열기 때문에, 오늘이 0번이면 **지연 스크롤 보정 없이도 항상 오늘이 1번**에 온다.
 * - 색은 모두 `@color`(res/values · res/values-night) 에서 읽어 시스템 라이트/다크 모드를 따른다.
 *
 * v1.2.1 — **위젯을 `2×2` ~ `4×7` 로 늘리고 줄여도 한 행(카드)의 높이는 `36dp` 로 고정**한다.
 * 이 `36dp` 는 v1.2.0 의 `2×3` 실측 행 높이(`(327 − 69 − 6) ÷ 7 = 36`) 그대로라, 크기를 바꿔도 글씨와
 * 줄 높이가 지금과 똑같고 **보이는 날 수만** 달라진다(2×3 은 지금처럼 7행).
 * 목록 영역에 행이 정수로 떨어지지 않고 남는 자투리(0~36dp)는 [listBottomPadDp] 로 목록 **아래 여백**으로
 * 비워, 다음 날짜가 반쯤 잘려 보이지 않고 온전한 행만 보인다.
 *
 * v1.1.9 — 목록에 날짜 사이 구분선(`@color/divider` 1dp)을 넣었다. 구분선은 행 사이에만 생기므로
 * 행 수 계산에서 `행 × 36 + (행 − 1) × 1` 로 함께 센다([listBottomPadDp]).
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

    /** 목록이 쓰지 않는 높이 — 머리말 24 + 구분선 1 + 목록 위 여백 1 + 꼬리말 29 + 위아래 여백 14. */
    private const val CHROME_DP = 69f

    /** 행 사이 구분선 높이(v1.1.9) — `ListView` 의 `dividerHeight` 1dp. */
    private const val DIVIDER_DP = 1f

    /**
     * 한 행(카드) 높이 — **모든 크기에서 고정**(v1.2.1).
     * v1.2.0 의 `2×3` 실측 행 높이 `(327 − 69 − 6) ÷ 7 = 36dp` 그대로다.
     * 행 내용 높이는 `16dp(날짜) + 3dp + 14dp(근무·메모)` = `33dp` 라 `36dp` 안에 위아래 `1.5dp` 씩 여유가 남고,
     * `2칸` 높이(≈`215dp`)에서도 **4행을 그대로 강행**한다 — `(215 − 69 − 3) ÷ 4 = 35.75` 로 카드 높이를 깎지 않고
     * `36dp` 를 쓴다(마지막 행이 아래에서 1dp 잘리지만 내용 여유 3dp 안이라 글씨는 잘리지 않는다).
     */
    private const val CARD_ROW_DP = 36f

    /** 위젯 높이를 알 수 없을 때(미리보기 등) 쓰는 행 높이 — 카드 높이와 같다. */
    private const val FALLBACK_ROW_DP = 36f

    /**
     * `2칸`(세로 2줄)로 본 위젯 높이의 상한(v1.2.1).
     * One UI 세로 홈 화면에서 한 칸이 약 `112dp` 라 2칸은 `215~230dp`, 3칸은 `327dp` 근처로 온다 —
     * 이 값 이하면 2칸으로 보고 **4행 강행**([CARD_ROW_DP] 참고) 규칙을 쓴다.
     */
    private const val TWO_CELL_MAX_DP = 250

    /** 2칸에서 보여 줄 행 수 — 카드 높이를 깎지 않고 4행을 그대로 넣는다(v1.2.1). */
    private const val TWO_CELL_ROWS = 4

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
            // v1.2.1 — 카드 높이가 고정이라, 목록 영역에 정수로 들어가지 않는 자투리(0~35dp)는
            // 목록 아래 여백으로 비운다. 다음 행이 반쯤 걸쳐 잘려 보이지 않고 온전한 행만 보인다.
            val bottomPad = (listBottomPadDp(context, appWidgetId) * context.resources.displayMetrics.density)
                .toInt()
            views.setViewPadding(R.id.widgetList, 0, 0, 0, bottomPad)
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
     * 인텐트(data URI)에 위젯 id · 행 높이 · [nonce] 를 넣어, 위젯마다 다른 어댑터(공장)를 쓰게 한다(v1.1.3).
     * v1.2.1 부터 행 높이는 `36dp` 고정이라 크기를 바꿔도 이 값은 그대로다 —
     * 크기 변경 때는 어댑터를 새로 만들지 않고 [build] 의 `setViewPadding` 만 다시 넣는다.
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
     * 한 행(카드) 높이(dp) — **위젯 크기와 상관없이 늘 [CARD_ROW_DP](36dp)** (v1.2.1).
     *
     * v1.2.0 까지는 `(위젯 높이 − 69 − 구분선) ÷ 7` 로 화면을 꼭 채우는 행 높이를 계산했는데,
     * 그러면 세로 칸을 늘릴수록 카드가 두꺼워져 글씨가 커진 것처럼 보였다. v1.2.1 은 반대로
     * **카드 높이를 고정**하고 보이는 날 수만 바꾼다 — 3칸이면 7행, 4칸이면 10행이 들어간다.
     * 남는 자투리는 [listBottomPadDp] 가 목록 아래 여백으로 비운다.
     */
    @Suppress("UNUSED_PARAMETER")
    fun rowHeightDp(context: Context, appWidgetId: Int): Float = FALLBACK_ROW_DP

    /** 목록 영역의 높이(dp) — 위젯 높이에서 머리말·꼬리말·여백([CHROME_DP])을 뺀 값. 모르면 0. */
    private fun listAreaDp(context: Context, appWidgetId: Int): Float {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp <= 0) return 0f
        return heightDp - CHROME_DP
    }

    /**
     * 목록 영역에 **온전히** 들어가는 행 수 (v1.2.1) — 행 높이 [CARD_ROW_DP] + 구분선 [DIVIDER_DP].
     * `2칸`([TWO_CELL_MAX_DP] 이하)은 카드 높이를 깎지 않고 **4행 강행**([TWO_CELL_ROWS]).
     */
    private fun visibleRows(context: Context, appWidgetId: Int): Int {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp in 1..TWO_CELL_MAX_DP) return TWO_CELL_ROWS
        val area = listAreaDp(context, appWidgetId)
        if (area <= 0f) return 0
        return floor((area + DIVIDER_DP) / (CARD_ROW_DP + DIVIDER_DP)).toInt().coerceAtLeast(1)
    }

    /**
     * 목록 아래 여백(dp) — 온전한 행(`행 × 36 + (행 − 1) × 1`)이 차지하고 남는 자투리(0~35dp) (v1.2.1).
     * 이만큼을 `ListView` 의 `paddingBottom` 으로 주면 다음 행이 반쯤 걸쳐 잘려 보이지 않는다.
     * 위젯 높이를 모르면(미리보기 등) 0 — 레이아웃 그대로 그린다.
     */
    fun listBottomPadDp(context: Context, appWidgetId: Int): Int {
        val rows = visibleRows(context, appWidgetId)
        val area = listAreaDp(context, appWidgetId)
        if (rows <= 0 || area <= 0f) return 0
        val used = rows * CARD_ROW_DP + (rows - 1) * DIVIDER_DP
        return floor(area - used).toInt().coerceAtLeast(0)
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
