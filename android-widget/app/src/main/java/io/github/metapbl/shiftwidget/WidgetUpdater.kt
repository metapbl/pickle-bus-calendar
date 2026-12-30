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
import android.util.TypedValue
import android.graphics.Paint
import android.graphics.Typeface
import android.view.View
import android.widget.RemoteViews
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.math.floor
import kotlin.math.roundToInt

data class LeaveSummary(
    val hire: LocalDate,
    val periodStart: LocalDate,
    val periodEnd: LocalDate,
    val total: Int,
    val used: Int,
    val remaining: Int
)

/**
 * 위젯 한 장을 그린다 (v1.2.2).
 * - 머리말·꼬리말은 여기서 그리고, 가운데 목록(오늘 ~ 60일 후, 61일)은
 *   `ListView` + [ShiftWidgetService] 가 채운다.
 * - 목록의 첫 행(인덱스 [CalendarRepo.TODAY_INDEX] = 0)이 **오늘**이다. 삼성 One UI 런처는 목록(`ListView`)을
 *   늘 인덱스 0 에서 열기 때문에, 오늘이 0번이면 **지연 스크롤 보정 없이도 항상 오늘이 1번**에 온다.
 * - 색은 모두 `@color`(res/values · res/values-night) 에서 읽어 시스템 라이트/다크 모드를 따른다.
 *
 * v1.2.3 — [rowHeightDp] 가 소수점을 **버리지 않는다**. v1.2.2 는 `floor(...)` 로 행 높이를 `1dp` 단위로
 * 내림했기 때문에, 버려진 소수점이 행 수만큼 쌓여 목록 아래에 빈틈이 생겼다. 긴 위젯(22행)에서는
 * `22 × 0.4dp ≈ 8.8dp` 가 남아 맨 아래에 **다음 날(`5(화)`)의 윗부분이 삐져나왔다**.
 * 이제 정확한 `Float`(예: `36.41dp`)을 그대로 넘기고, `setViewLayoutHeight` 가 화면 밀도로
 * **픽셀로 반올림**해 행마다 같은 높이로 놓는다(`floor` 로 잃던 `1dp` 단위 오차가 사라진다).
 *
 * v1.2.2 — **카드가 중간에 잘리지 않게 목록 영역을 행 수로 균등 분할**한다(v1.2.0 방식 복원).
 * 1) 목록 영역(`위젯 높이 − 85dp`)에 기준 높이 [CARD_ROW_DP](36dp)로 **들어갈 수 있는 행 수**를 세고,
 * 2) 그 행들이 영역을 꼭 채우도록 **한 행 높이를 다시 나눈다**([rowHeightDp]). 남는 자투리는 행 높이 안으로
 * 균등하게 흡수되므로, 맨 아래에 반쯤 걸친 카드가 생기지 않고 첫 행의 윗선도 늘 영역 맨 위에 딱 맞는다.
 *
 * v1.2.1 은 카드 높이를 `36dp` 로 고정하고 남는 자투리를 `setViewPadding` 으로 목록 아래 여백에 비웠는데,
 * 삼성 One UI 런처가 주는 `OPTION_APPWIDGET_MAX_HEIGHT` 가 실제 높이보다 2~3dp 크면 그 여백만큼 목록이
 * 줄어 마지막 행(`4(월) | 오전`)의 아래가 잘렸다. v1.2.2 는 **`setViewPadding` 을 쓰지 않고**(패딩 0),
 * [CHROME_DP] 를 실제 높이보다 3dp 크게 잡아 그 오차를 미리 빼 둔다 — 오차가 남아도 행 높이 안의 여유
 * (행 내용 33dp)가 받아 내 글씨는 잘리지 않는다.
 *
 * v1.1.9 — 목록에 날짜 사이 구분선(`@color/divider` 1dp)을 넣었다. 구분선은 행 사이에만 생기므로
 * 행 수·행 높이 계산에서 `(행 − 1) × 1dp` 로 함께 센다([visibleRows] · [rowHeightDp]).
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

    /**
     * 목록이 쓰지 않는 높이 — 위 여백 8 + 머리말 24 + 구분선 1 + 목록 위 여백 1 + 꼬리말 48 = 82dp.
     * v1.2.2 — 삼성 One UI 런처의 `OPTION_APPWIDGET_MAX_HEIGHT` 가 실제 높이보다 2~3dp 크게 오는 오차를
     * 미리 빼 두도록 **3dp 여유를 더한 `85dp`** 를 쓴다(목록 영역을 조금 작게 잡아 마지막 카드가 잘리지 않는다).
     */
    private const val CHROME_DP = 85f

    /** 행 사이 구분선 높이(v1.1.9) — `ListView` 의 `dividerHeight` 1dp. */
    private const val DIVIDER_DP = 1f

    /**
     * 카드 한 줄의 **기준** 높이(v1.2.2) — 목록 영역에 몇 행이 들어가는지 셀 때 쓴다.
     * 행 내용(`16dp` 날짜 + `3dp` + `14dp` 근무·메모)이 잘리지 않는 최소 높이 `33dp` 보다 3dp 여유를 둔 값이다.
     * 실제 카드 높이는 [rowHeightDp] 가 목록 영역을 행 수로 **균등 분할**해 정하고, 이 값 아래로는 내려가지 않는다.
     */
    private const val CARD_ROW_DP = 36f

    /** 위젯 높이를 알 수 없을 때(미리보기 등) 쓰는 행 높이 — 기준 카드 높이와 같다. */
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

    /** 푸터의 마지막 갱신 시각 ("HH:mm 갱신", 좁으면 "HH:mm"). */
    private val TIME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("HH:mm")

    /** 꼬리말 글자가 못 쓰는 폭: 왼쪽 12 + ↻ 36 + ⚙️ 38, 잰 값의 오차 2. 글자는 12sp (widget_shift.xml). */
    private const val FOOTER_USED_DP = 88f
    private const val FOOTER_SP = 12f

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

        // v1.2.6 — 배경만 투명해지고 글씨와 오늘 행은 그대로다.
        views.setInt(R.id.widgetBg, "setImageAlpha", ((1 - ShiftConfig.transparency(context) / 100f) * 255).roundToInt())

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
        val updated = LocalTime.now().format(TIME_FORMAT)
        val updatedFull = context.getString(R.string.widget_updated_at, updated)
        views.setTextViewText(R.id.ftrUpdated, if (fitsFooter(context, appWidgetId, updatedFull)) updatedFull else updated)
        views.setContentDescription(R.id.ftrUpdated, updatedFull)
        views.setOnClickPendingIntent(R.id.hdrRefresh, refreshIntent(context))
        views.setOnClickPendingIntent(R.id.hdrRefreshSpin, refreshIntent(context))
        views.setOnClickPendingIntent(R.id.hdrSettings, openAppIntent(context, SETTINGS_REQUEST))
        views.setOnClickPendingIntent(R.id.hdrLeave, openAppIntent(context, LEAVE_REQUEST))
        views.setViewVisibility(R.id.hdrRefresh, if (spinning) View.GONE else View.VISIBLE)
        views.setViewVisibility(R.id.hdrRefreshSpin, if (spinning) View.VISIBLE else View.GONE)

        if (!spinning) {
            // v1.2.2 — 목록에 패딩을 넣지 않는다(`setViewPadding` 제거). 행 높이가 목록 영역을
            // 균등 분할해 꼭 채우므로([rowHeightDp]) 아래 여백을 따로 비울 필요가 없고,
            // 런처가 알려 준 높이와 실제 높이가 몇 dp 어긋나도 그 여백 때문에 마지막 행이 잘리지 않는다.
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
     * v1.2.2 — 행 높이가 위젯 크기에서 나오므로(`2칸` 42.67dp · `3칸` 39.5dp · `7칸` 37.39dp), 크기를 바꾸면
     * 이 data URI 의 행 높이가 함께 바뀌어 런처가 **새 행 높이로 목록을 다시 만든다**.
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
     * 한 행(카드) 높이(dp) — 목록 영역을 [visibleRows] 개 행으로 **균등 분할**한 값 (v1.2.2).
     *
     * `(목록 영역 − (행 수 − 1) × 구분선 1dp) ÷ 행 수` 를 **소수점 그대로** 돌려주고, [CARD_ROW_DP](36dp) 아래로는
     * 내려가지 않는다. 이렇게 하면 남는 자투리가 행 높이 안으로 흡수되어 **맨 아래에 반쯤 걸친 카드가 생기지 않고**
     * 첫 행의 윗선이 목록 영역 맨 위에 딱 맞는다. 위젯 높이를 모르면 [FALLBACK_ROW_DP].
     *
     * v1.2.3 — v1.2.2 는 여기서 `floor(...)` 로 `1dp` 단위 내림을 했는데, 버려진 소수점이 행 수만큼 쌓여
     * (22행에서 `≈ 8.8dp`) 목록 아래에 빈틈이 생기고 다음 날이 삐져나왔다. 지금은 소수점을 버리지 않는다 —
     * `listIntent` 의 `key` 는 `%.2f` 이고, `RemoteViews.setViewLayoutHeight` 는 이 값을 화면 밀도로 곱해
     * 픽셀 단위로 반올림해 넣는다. 행마다 같은 픽셀 높이가 되므로 `1dp` 단위로 버리던 오차는 사라지고,
     * 남는 것은 픽셀 반올림 오차뿐이다(행 높이를 같은 값으로 반올림하므로 최악의 경우 `0.5px × 행 수`).
     *
     * 예) `2칸`(≈215dp) → 3행 × 42.67dp · `3칸`(≈327dp) → 6행 × 39.5dp · `7칸`(≈775dp) → 18행 × 37.39dp.
     */
    fun rowHeightDp(context: Context, appWidgetId: Int): Float {
        val area = listAreaDp(context, appWidgetId)
        val rows = visibleRows(context, appWidgetId)
        if (area <= 0f || rows <= 0) return FALLBACK_ROW_DP
        // v1.2.3 — 소수점을 버리지 않는다(v1.2.2 는 floor 로 1dp 단위 내림 → 행 수만큼 빈틈이 쌓였다).
        return ((area - (rows - 1) * DIVIDER_DP) / rows).coerceAtLeast(CARD_ROW_DP)
    }

    /** 목록 영역의 높이(dp) — 위젯 높이에서 머리말·꼬리말·여백([CHROME_DP])을 뺀 값. 모르면 0. */
    private fun listAreaDp(context: Context, appWidgetId: Int): Float {
        val heightDp = widgetHeightDp(context, appWidgetId)
        if (heightDp <= 0) return 0f
        return heightDp - CHROME_DP
    }

    /**
     * 목록 영역에 기준 높이 [CARD_ROW_DP](36dp)로 **들어갈 수 있는 행 수** (v1.2.2).
     * `floor((목록 영역 + 구분선) ÷ (기준 행 높이 + 구분선))` — 행 사이에만 구분선이 생기므로 +1 을 더해 센다.
     * 실제 행 높이는 이 수로 영역을 나눠 정해지므로([rowHeightDp]) 자투리가 남지 않는다.
     */
    private fun visibleRows(context: Context, appWidgetId: Int): Int {
        val area = listAreaDp(context, appWidgetId)
        if (area <= 0f) return 0
        return floor((area + DIVIDER_DP) / (CARD_ROW_DP + DIVIDER_DP)).toInt().coerceAtLeast(1)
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

    /** 꼬리말에 [text] 가 잘리지 않고 들어가는지. 폭은 세로면 MIN_WIDTH, 가로면 MAX_WIDTH 이고, 모르면 false. */
    private fun fitsFooter(context: Context, appWidgetId: Int, text: String): Boolean {
        if (appWidgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return false
        val portrait = context.resources.configuration.orientation == Configuration.ORIENTATION_PORTRAIT
        val widthDp = AppWidgetManager.getInstance(context).getAppWidgetOptions(appWidgetId).getInt(
            if (portrait) AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH else AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        )
        val metrics = context.resources.displayMetrics
        val paint = Paint().apply { textSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, FOOTER_SP, metrics) }
        return paint.measureText(text) <= (widthDp - FOOTER_USED_DP) * metrics.density
    }

    /** 현재 연차 주기의 부여·사용·잔여. 입사일이 없으면 null. */
    fun leaveSummary(context: Context): LeaveSummary? {
        val hire = ShiftConfig.hireDate(context) ?: return null
        val basis = ShiftConfig.leaveBasis(context)
        val today = LocalDate.now()
        val periodYear = LeaveCalc.periodYearFor(hire, basis, today)
        val range = LeaveCalc.periodRange(hire, basis, periodYear)
        val usedInHireYear = if (LeaveCalc.needsHireYearUse(hire, basis, periodYear)) {
            usedLeave(context, LeaveCalc.periodRange(hire, basis, hire.year))
        } else {
            0
        }
        val total = LeaveCalc.totalLeave(hire, basis, periodYear, today, usedInHireYear)
        val used = usedLeave(context, range)
        return LeaveSummary(hire, range.first, range.second, total, used, total - used)
    }

    private fun usedLeave(context: Context, range: Pair<LocalDate, LocalDate>): Int {
        if (!CalendarRepo.hasPermission(context)) return 0
        return CalendarRepo.dayData(context, range.first, range.second)
            .values
            .count { LeaveCalc.isLeaveShift(it.shift) }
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
