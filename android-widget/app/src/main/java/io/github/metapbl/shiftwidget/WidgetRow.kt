package io.github.metapbl.shiftwidget

import android.content.Context
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 위젯 목록의 한 행([R.layout.item_widget_day])을 그린다 — v1.0.9 의 7일 표 한 줄과 같은 규칙.
 * - 날짜: `M.d(요일)` 은 **1일**과 **목록 1번(= 오늘)** 뿐이고 나머지 날은 `d(요일)` 이다(v1.1.5).
 *   예) 오늘 `12.13(일)` · 다음 달 1일 `1.1(금)` · 그 밖 `14(월)`
 * - 날짜·요일 색: 오늘 `@color/date_today`, 일요일·공휴일 `@color/date_sun`, 토요일 `@color/date_sat`,
 *   평일 `@color/date_text` — 라이트/다크 값은 res/values · res/values-night 가 정한다(v1.1.1)
 * - 근무 막대: 근무 이름별 원색 2×14dp (근무가 없는 날은 감춤)
 * - 근무명: 이름별 글자색 16sp (다크는 흰색 쪽으로, 라이트는 먹색 쪽으로 섞는다)
 * - 2행 메모: `· A · B` 11.5sp 전체 폭 가운데 정렬, 한 줄 말줄임.
 *   메모가 없는 날도 이 자리(14dp)를 비워 둔다(INVISIBLE) — 모든 행의 1행 세로 위치를 같게 하기 위해서다(v1.1.7)
 *   1행과 이 줄 사이는 3dp 띄운다(item_widget_day.xml 의 layout_marginTop, v1.1.9 — v1.1.8 은 2dp)
 * - 오늘 행: 둥근 바탕(@drawable/bg_row_today, 8dp)만 — 테두리·왼쪽 강조선 없음(v1.1.6)
 */
internal object WidgetRow {

    private val DOW = arrayOf("일", "월", "화", "수", "목", "금", "토")

    fun bind(
        context: Context,
        views: RemoteViews,
        day: LocalDate,
        cell: CalendarRepo.DayData?,
        isToday: Boolean
    ) {
        val shift = cell?.shift
        val colorInt = ShiftCatalog.colorInt(shift)
        val dateColor = when {
            isToday -> context.getColor(R.color.date_today)
            cell?.holiday == true || day.dayOfWeek == DayOfWeek.SUNDAY ->
                context.getColor(R.color.date_sun)
            day.dayOfWeek == DayOfWeek.SATURDAY -> context.getColor(R.color.date_sat)
            else -> context.getColor(R.color.date_text)
        }

        // v1.1.5 — 1일과 목록 1번(오늘)은 `M.d`, 나머지는 `d`.
        // 오늘은 늘 인덱스 0(CalendarRepo.TODAY_INDEX)이라 position == 0 이 곧 isToday 다.
        val number = when {
            day.dayOfMonth == 1 -> "${day.monthValue}.1"
            isToday -> "${day.monthValue}.${day.dayOfMonth}"
            else -> day.dayOfMonth.toString()
        }
        views.setTextViewText(R.id.dnum, number)
        views.setTextColor(R.id.dnum, dateColor)
        views.setTextViewText(R.id.ddow, "(${DOW[day.dayOfWeek.value % 7]})")
        views.setTextColor(R.id.ddow, dateColor)

        views.setViewVisibility(R.id.bar, if (colorInt != null) View.VISIBLE else View.INVISIBLE)
        if (colorInt != null) {
            views.setInt(R.id.bar, "setBackgroundColor", colorInt)
        }
        views.setTextViewText(R.id.wk, shift?.let { ShiftCatalog.displayName(it) } ?: "")
        views.setTextColor(R.id.wk, ShiftCatalog.textColor(context, shift))

        val memos = cell?.memos ?: emptyList()
        // v1.1.7 — 메모가 없는 날은 2행을 GONE 이 아니라 INVISIBLE 로 둔다.
        // 자리(14dp)는 늘 차지하므로 행 내용 높이가 메모 유무와 상관없이 같고, 모든 행의
        // `날짜 | 근무명`(1행) 세로 위치가 1px 오차 없이 일치한다(레이아웃 주석 참고).
        // v1.1.9 — 1행과의 사이는 레이아웃의 layout_marginTop 3dp(v1.1.8 은 2dp)로 띄운다(Visibility 와 무관하게 늘 적용).
        views.setViewVisibility(R.id.mm, if (memos.isEmpty()) View.INVISIBLE else View.VISIBLE)
        views.setTextViewText(
            R.id.mm,
            if (memos.isEmpty()) "" else "· " + memos.joinToString(" · ")
        )
        views.setTextColor(R.id.mm, context.getColor(R.color.memo))

        views.setInt(
            R.id.itemRoot,
            "setBackgroundResource",
            if (isToday) R.drawable.bg_row_today else R.drawable.bg_row_plain
        )
    }
}
