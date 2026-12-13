package io.github.metapbl.shiftwidget

import android.content.Context
import android.content.Intent
import android.widget.RemoteViews
import android.widget.RemoteViewsService
import java.time.LocalDate

/**
 * 위젯 가운데 목록(`widgetList`)을 채우는 서비스 (v1.1.0).
 *
 * 위젯 한 장은 61행짜리 `ListView` 다 — 인덱스 0 이 오늘의 [CalendarRepo.PAST_DAYS]일 전,
 * 인덱스 [CalendarRepo.TODAY_INDEX] 가 오늘, 마지막 인덱스 [CalendarRepo.PAST_DAYS] + [CalendarRepo.FUTURE_DAYS] 가
 * 오늘의 [CalendarRepo.FUTURE_DAYS]일 후다. 기본 스크롤 위치는 오늘(`WidgetUpdater`)이 잡는다.
 *
 * 데이터는 [ShiftWidgetFactory] 가 `onDataSetChanged()` 에서 한 번에 읽고, `getViewAt()` 은
 * 이미 읽은 값을 그리기만 한다(목록을 빠르게 넘겨도 캘린더를 다시 조회하지 않는다).
 */
class ShiftWidgetService : RemoteViewsService() {

    override fun onGetViewFactory(intent: Intent): RemoteViewsFactory =
        ShiftWidgetFactory(applicationContext)
}

/** 61일 목록의 한 행씩 [R.layout.item_widget_day] 로 그린다. */
class ShiftWidgetFactory(private val context: Context) : RemoteViewsService.RemoteViewsFactory {

    /** 이번에 읽은 목록의 기준일 — 자정을 넘겨 다시 읽기 전까지 고정. */
    private var today: LocalDate = LocalDate.now()

    /** 날짜별 근무·메모. 읽기 전이나 캘린더 오류일 때는 날짜만 그린다. */
    private var data: Map<LocalDate, CalendarRepo.DayData> = emptyMap()

    override fun onCreate() {
        load()
    }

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
        val day = CalendarRepo.dayAt(today, position)
        WidgetRow.bind(views, day, data[day], position == CalendarRepo.TODAY_INDEX)
        return views
    }

    override fun getLoadingView(): RemoteViews? = null

    override fun getViewTypeCount(): Int = 1

    override fun getItemId(position: Int): Long = position.toLong()

    override fun hasStableIds(): Boolean = true
}
