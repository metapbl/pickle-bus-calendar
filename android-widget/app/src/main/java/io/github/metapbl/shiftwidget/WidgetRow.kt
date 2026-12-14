package io.github.metapbl.shiftwidget

import android.content.Context
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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
 * - 2행(v1.2.0) — 좌우 두 칸, 1행과 3dp 띄우고 높이 14dp 고정
 *   · 왼쪽 `tvSpecial`(날짜 아래, 시작선 4dp): 내장 표의 **공휴일(빨강 `@color/date_sun`)** 과
 *     **24절기·기념일·세시풍속(노랑 `@color/special_amber`)** 을 **맨 앞 점 없이** ` · ` 로 이어 쓴다.
 *     한 날에 두세 개가 겹치면(예: `현충일 · 망종`) 그대로 이어 붙이고, 색만 항목별로 나눈다([specialText]).
 *   · 오른쪽 `mm`(색깔 구분자 `bar` 아래 63dp 지점부터): 개인 메모를 **맨 앞 점 `· `** 을 찍어
 *     `@color/memo` 회색 왼쪽 정렬로 쓴다.
 *   · 폭(확정안) — 메모가 없는 날은 `tvSpecialWide`(weight 1)가 오른쪽 끝까지 넓게 펴져
 *     긴 이름이 잘리지 않고, 메모가 있는 날은 `tvSpecialNarrow`(63dp) + `mm`(weight 1)로 나눈다.
 *     `RemoteViews` 의 `setViewLayoutWidth` 는 Android 12+ 전용이라, 두 형태를 XML 에 두고
 *     `setViewVisibility` 로만 바꾼다(모든 안드로이드 버전에서 같은 결과).
 *   · 메모가 없는 날도 2행 자리(14dp)는 늘 남는다 — 모든 행의 `날짜 | 근무명`(1행) 세로 위치가 같다(v1.1.7).
 * - 오늘 행: 둥근 바탕(@drawable/bg_row_today, 8dp)만 — 테두리·왼쪽 강조선 없음(v1.1.6)
 */
internal object WidgetRow {

    private val DOW = arrayOf("일", "월", "화", "수", "목", "금", "토")

    /** 2행 왼쪽 칸과 오른쪽 메모 칸을 가르는 구분 — 항목 사이에도 같은 글자를 쓴다. */
    private const val SEPARATOR = " · "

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
        val special = specialText(context, cell)

        // v1.2.0 — 2행은 좌우 두 칸. 메모 유무로 폭 배분만 바꾼다(높이는 늘 14dp).
        //   메모 없음 → 왼쪽 넓은 칸(tvSpecialWide)이 오른쪽 끝까지, mm·narrow 는 감춤
        //   메모 있음 → 왼쪽 63dp(tvSpecialNarrow, `bar` 아래 시작) + 오른쪽 mm(weight 1)
        //     절기가 없는 날도 왼쪽 칸(63dp)은 **비워 둔 채로 보여** 메모 시작선(점)을 모든 행에서
        //     색깔 구분자(`bar`) 아래로 맞춘다(확정안).
        // GONE 을 써도 2행 줄 높이가 14dp 로 고정돼 있어 행 높이·1행 세로 위치는 그대로다(v1.1.7).
        views.setTextViewText(R.id.tvSpecialWide, special ?: "")
        views.setTextViewText(R.id.tvSpecialNarrow, special ?: "")
        views.setViewVisibility(
            R.id.tvSpecialWide,
            if (special != null && memos.isEmpty()) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(
            R.id.tvSpecialNarrow,
            if (memos.isNotEmpty()) View.VISIBLE else View.GONE
        )
        views.setViewVisibility(R.id.mm, if (memos.isEmpty()) View.GONE else View.VISIBLE)
        views.setTextViewText(
            R.id.mm,
            if (memos.isEmpty()) "" else "· " + memos.joinToString(SEPARATOR)
        )
        views.setTextColor(R.id.mm, context.getColor(R.color.memo))

        views.setInt(
            R.id.itemRoot,
            "setBackgroundResource",
            if (isToday) R.drawable.bg_row_today else R.drawable.bg_row_plain
        )
    }

    /**
     * 2행 왼쪽 칸의 글 — 공휴일(빨강) 먼저, 그다음 절기·기념일·풍속(노랑)을 ` · ` 로 잇는다.
     * 항목마다 색이 다르므로 `SpannableString` + [ForegroundColorSpan] 으로 한 줄 안에서 나눈다.
     * 구분자(` · `)는 앞 항목의 색을 그대로 쓴다. 보여 줄 것이 없으면 null.
     */
    private fun specialText(context: Context, cell: CalendarRepo.DayData?): CharSequence? {
        if (cell == null) return null
        val holidayColor = context.getColor(R.color.date_sun)
        val specialColor = context.getColor(R.color.special_amber)

        val parts = ArrayList<String>(cell.holidayNames.size + cell.specials.size)
        val colors = ArrayList<Int>(parts.size)
        for (name in cell.holidayNames) {
            parts.add(name)
            colors.add(holidayColor)
        }
        for (name in cell.specials) {
            parts.add(name)
            colors.add(specialColor)
        }
        if (parts.isEmpty()) return null

        val text = StringBuilder()
        // (시작, 끝, 색) — 글을 다 만든 뒤 SpannableString 에 얹는다.
        val spans = ArrayList<IntArray>(parts.size * 2)
        for (i in parts.indices) {
            if (i > 0) {
                val start = text.length
                text.append(SEPARATOR)
                spans.add(intArrayOf(start, text.length, colors[i - 1]))
            }
            val start = text.length
            text.append(parts[i])
            spans.add(intArrayOf(start, text.length, colors[i]))
        }

        val spannable = SpannableString(text.toString())
        for (span in spans) {
            spannable.setSpan(
                ForegroundColorSpan(span[2]),
                span[0],
                span[1],
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return spannable
    }
}
