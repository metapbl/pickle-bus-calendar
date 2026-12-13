package io.github.metapbl.shiftwidget

import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.TypedValue
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate

/**
 * 위젯 가운데 목록(`widgetList`)을 채우는 서비스 (v1.1.0, 행 높이 v1.1.1).
 *
 * 위젯 한 장은 61행짜리 `ListView` 다 — 인덱스 0 이 오늘의 [CalendarRepo.PAST_DAYS]일 전,
 * 인덱스 [CalendarRepo.TODAY_INDEX] 가 오늘, 마지막 인덱스 [CalendarRepo.PAST_DAYS] + [CalendarRepo.FUTURE_DAYS] 가
 * 오늘의 [CalendarRepo.FUTURE_DAYS]일 후다. 기본 스크롤 위치는 오늘(`WidgetUpdater`)이 잡는다.
 *
 * 한 행 높이는 [WidgetUpdater.rowHeightDp] 가 위젯 높이에서 계산해 인텐트로 넘겨 주고,
 * 여기서 `setViewLayoutHeight` 로 넣어 한 화면에 7행이 꼭 차게 한다(Android 12+).
 *
 * 데이터는 [ShiftWidgetFactory] 가 `onDataSetChanged()` 에서 한 번에 읽고, `getViewAt()` 은
 * 이미 읽은 값을 그리기만 한다(목록을 빠르게 넘겨도 캘린더를 다시 조회하지 않는다).
 *
 * v1.1.2 — `onDataSetChanged()` 는 **읽기만** 한다. v1.1.1 은 여기서 350ms 뒤 `updateAll()` 을 불러
 * `setRemoteAdapter` 가 담긴 `updateAppWidget()` 을 다시 적용했고, 런처가 그때마다 `onDataSetChanged()` 를
 * 다시 부르면서 **무한 새로고침 루프**가 돌았다. 지금은 이 함수가 위젯을 다시 그리지 않으므로 루프가 생길 수 없다.
 */
class ShiftWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ShiftWidgetFactory(
            applicationContext,
            intent.getFloatExtra(WidgetUpdater.EXTRA_ROW_HEIGHT_DP, 0f)
        )
}

/** 61일 목록의 한 행씩 [R.layout.item_widget_day] 로 그린다. */
class ShiftWidgetFactory(
    private val context: Context,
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
     * 목록 데이터만 다시 읽는다. 여기서 `updateAppWidget()`·`setRemoteAdapter()`·지연 호출을 하지 않는다(v1.1.2).
     * 오늘 위치를 다시 잡는 일은 [WidgetUpdater] 가 `setScrollPosition` 만 담아 한 번 처리한다.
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
            // 위젯 높이에 맞춰 7행이 꼭 차도록 행 높이를 고정한다.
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
