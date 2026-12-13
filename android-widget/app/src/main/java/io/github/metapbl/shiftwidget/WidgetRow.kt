package io.github.metapbl.shiftwidget

import android.graphics.Color
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 위젯 목록의 한 행([R.layout.item_widget_day])을 그린다 — v1.0.9 의 7일 표 한 줄과 같은 규칙.
 * - 날짜·요일 색: 오늘 `#F2F6FA`, 일요일·공휴일 `#FF6B78`, 토요일 `#4D8EFF`, 평일 `#E6EDF5`
 * - 근무 막대: 근무 이름별 원색 2×14dp (근무가 없는 날은 감춤)
 * - 근무명: 이름별 글자색(원색 + 흰색 42%) 16sp
 * - 2행 메모: `· A · B` 11.5sp 전체 폭 가운데 정렬, 한 줄 말줄임 (없으면 빈 줄)
 * - 오늘 행: 은은한 파랑 바탕 + 왼쪽 2dp 선
 */
internal object WidgetRow {

    private val DOW = arrayOf("일", "월", "화", "수", "목", "금", "토")

    private val COLOR_DAY = Color.parseColor("#E6EDF5")
    private val COLOR_SUN = Color.parseColor("#FF6B78")
    private val COLOR_SAT = Color.parseColor("#4D8EFF")
    private val COLOR_TODAY = Color.parseColor("#F2F6FA")
    private val COLOR_MEMO = Color.parseColor("#8B98A8")

    fun bind(
        views: RemoteViews,
        day: LocalDate,
        cell: CalendarRepo.DayData?,
        isToday: Boolean
    ) {
        val shift = cell?.shift
        val colorInt = ShiftCatalog.colorInt(shift)
        val dateColor = when {
            isToday -> COLOR_TODAY
            cell?.holiday == true || day.dayOfWeek == DayOfWeek.SUNDAY -> COLOR_SUN
            day.dayOfWeek == DayOfWeek.SATURDAY -> COLOR_SAT
            else -> COLOR_DAY
        }

        val number = if (day.dayOfMonth == 1) "${day.monthValue}.1" else day.dayOfMonth.toString()
        views.setTextViewText(R.id.dnum, number)
        views.setTextColor(R.id.dnum, dateColor)
        views.setTextViewText(R.id.ddow, "(${DOW[day.dayOfWeek.value % 7]})")
        views.setTextColor(R.id.ddow, dateColor)

        views.setViewVisibility(R.id.bar, if (colorInt != null) View.VISIBLE else View.INVISIBLE)
        if (colorInt != null) {
            views.setInt(R.id.bar, "setBackgroundColor", colorInt)
        }
        views.setTextViewText(R.id.wk, shift?.let { ShiftCatalog.displayName(it) } ?: "")
        views.setTextColor(R.id.wk, ShiftCatalog.textColor(shift))

        val memos = cell?.memos ?: emptyList()
        views.setTextViewText(
            R.id.mm,
            if (memos.isEmpty()) "" else "· " + memos.joinToString(" · ")
        )
        views.setTextColor(R.id.mm, COLOR_MEMO)

        views.setInt(
            R.id.itemRoot,
            "setBackgroundResource",
            if (isToday) R.drawable.bg_row_today else R.drawable.bg_row_plain
        )
        views.setViewVisibility(R.id.tline, if (isToday) View.VISIBLE else View.INVISIBLE)
    }
}
