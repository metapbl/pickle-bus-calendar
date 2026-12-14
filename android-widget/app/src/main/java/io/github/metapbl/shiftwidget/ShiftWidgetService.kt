package io.github.metapbl.shiftwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate

/**
 * 위젯 가운데 목록(`widgetList`)을 채우는 서비스 (v1.1.0, 행 높이 균등 분할 v1.2.2, 범위 v1.2.1).
 *
 * 위젯 한 장은 61행짜리 `ListView` 다 — **인덱스 0 이 오늘**([CalendarRepo.TODAY_INDEX]),
 * 마지막 인덱스 [CalendarRepo.DAYS_AFTER] 가 오늘의 60일 후다(v1.2.1). 지난 날짜는 목록에 없다.
 * 오늘이 인덱스 0 이라 런처가 목록을 기본 위치(0번)에서 열면 그대로 **오늘이 1번**에 온다.
 *
 * 한 행 높이는 v1.2.2 부터 **위젯 크기에 따라 달라진다** — `WidgetUpdater.rowHeightDp` 가 목록 영역을
 * 행 수로 균등 분할한 값(`2칸` 47dp · `3칸` 41.67dp · `7칸` 36.05dp, v1.2.3 부터 소수점 그대로)이고,
 * 여기서 `setViewLayoutHeight` 로 넣는다(Android 12+). `setViewLayoutHeight` 는 이 dp 값을 화면 밀도로 곱해
 * **픽셀로 반올림**해 넣으므로 행마다 높이가 같다.
 * 위젯이 커지면 같은 카드가 더 많이 보이고, 카드는 늘 목록 영역을 꽉 채운다(반쯤 잘린 행이 없다).
 *
 * 데이터는 [ShiftWidgetFactory] 가 `onDataSetChanged()` 에서 한 번에 읽고, `getViewAt()` 은
 * 이미 읽은 값을 그리기만 한다(목록을 빠르게 넘겨도 캘린더를 다시 조회하지 않는다).
 *
 * v1.1.2 — `onDataSetChanged()` 는 **읽기만** 한다. v1.1.1 은 여기서 350ms 뒤 `updateAll()` 을 불러
 * `setRemoteAdapter` 가 담긴 `updateAppWidget()` 을 다시 적용했고, 런처가 그때마다 `onDataSetChanged()` 를
 * 다시 부르면서 **무한 새로고침 루프**가 돌았다. 지금은 이 함수가 위젯을 다시 그리지 않으므로 루프가 생길 수 없다.
 *
 * v1.1.4 — 오늘이 인덱스 0 이 되어 v1.1.3 의 지연 스크롤 예약(`consumeScrollToToday` →
 * `scheduleScrollOnly`)이 필요 없어졌다. 이제 `onDataSetChanged()` 는 **데이터를 읽기만** 한다.
 */
class ShiftWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ShiftWidgetFactory(
            applicationContext,
            intent.getIntExtra(
                AppWidgetManager.EXTRA_APPWIDGET_ID,
                AppWidgetManager.INVALID_APPWIDGET_ID
            ),
            intent.getFloatExtra(WidgetUpdater.EXTRA_ROW_HEIGHT_DP, 0f)
        )
}

/** 61일 목록의 한 행씩 [R.layout.item_widget_day] 로 그린다. */
class ShiftWidgetFactory(
    private val context: Context,
    /**
     * 이 목록을 쓰는 위젯 id — 인텐트 계약(어댑터를 위젯별로 나누는 data URI)의 일부라 그대로 받아 둔다.
     * v1.1.4 에서는 이 값을 쓰는 스크롤 보정이 없어졌다(오늘이 인덱스 0 이라 보정이 필요 없다).
     */
    appWidgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID,
    /** 한 행 높이(dp) — 0 이면 레이아웃의 minHeight·내용 높이를 그대로 쓴다. */
    private val rowHeightDp: Float = 0f
) : RemoteViewsService.RemoteViewsFactory {

    /** 이번에 읽은 목록의 기준일 — 자정을 넘겨 다시 읽기 전까지 고정. */
    private var today: LocalDate = LocalDate.now()

    /** 날짜별 근무·메모. 읽기 전이나 캘린더 오류일 때는 날짜만 그린다. */
    private var data: Map<LocalDate, CalendarRepo.DayData> = emptyMap()

    override fun onCreate() {
        load()
    }

    /**
     * 목록 데이터를 다시 읽는다.
     * 여기서 `updateAppWidget()`·`setRemoteAdapter()` 를 부르지 않으므로 런처가 데이터를 다시 읽을 일이 없다(v1.1.2).
     * 오늘이 인덱스 0 이라 스크롤 위치를 다시 잡을 필요도 없다(v1.1.4).
     */
    override fun onDataSetChanged() {
        load()
    }

    override fun onDestroy() {
        data = emptyMap()
    }

    private fun load() {
        val now = LocalDate.now()
        today = now
        data = try {
            CalendarRepo.dayData(context, CalendarRepo.rangeStart(now), CalendarRepo.rangeEnd(now))
        } catch (e: Exception) {
            // 권한이 없거나 캘린더를 못 읽어도 날짜 줄은 그린다.
            emptyMap()
        }
    }

    override fun getCount(): Int = CalendarRepo.TOTAL_DAYS

    override fun getViewAt(position: Int): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.item_widget_day)
        if (rowHeightDp > 0f && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            // 카드 높이를 위젯 크기에 맞춰 균등 분할한 값으로 고정한다 — 목록 영역을 꽉 채워 반쯤 걸친 행이 없다(v1.2.2).
            views.setViewLayoutHeight(
                R.id.itemRoot,
                rowHeightDp,
                TypedValue.COMPLEX_UNIT_DIP
            )
        }
        val day = CalendarRepo.dayAt(today, position)
        WidgetRow.bind(context, views, day, data[day], position == CalendarRepo.TODAY_INDEX)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true
}
