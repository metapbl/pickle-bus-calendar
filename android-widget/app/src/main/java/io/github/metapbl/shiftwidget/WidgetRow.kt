package io.github.metapbl.shiftwidget

import android.content.Context
import android.text.SpannableString
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.ForegroundColorSpan
import android.view.View
import android.widget.RemoteViews
import java.time.DayOfWeek
import java.time.LocalDate

/**
 * 위젯 목록의 한 행([R.layout.item_widget_day])을 그린다 — v1.2.1 **A안**(확정) + v1.2.4 개인기념일.
 *
 * - 왼쪽 칸(`colLeft`, 62dp 고정) — 날짜·근무가 세로로 묶인다.
 *   · 날짜: `M.d(요일)` 은 **1일**과 **목록 1번(= 오늘)** 뿐이고 나머지 날은 `d(요일)` 이다(v1.1.5).
 *     예) 오늘 `12.14(일)` · 다음 달 1일 `1.1(금)` · 그 밖 `15(월)`
 *   · 날짜·요일 색: 오늘 `@color/date_today`, 일요일·공휴일 `@color/date_sun`, 토요일 `@color/date_sat`,
 *     평일 `@color/date_text` — 라이트/다크 값은 res/values · res/values-night 가 정한다(v1.1.1)
 *   · 근무: 근무 이름별 원색 막대 2×11dp(근무가 없는 날은 감춤) + 근무명 12.5sp(이름별 글자색)
 * - 오른쪽 칸(`colRight`, weight 1) — 두 줄, 모두 11.5sp
 *   · 1행 `tvRight1`: 내장 표의 **공휴일(빨강 `@color/date_sun`)** 과 **24절기·기념일·세시풍속
 *     (노랑 `@color/special_amber`)** 을 **맨 앞 점 없이** ` · ` 로 이어 쓴다. 한 날에 두세 개가 겹치면
 *     (예: `현충일 · 망종`) 그대로 이어 붙이고 색만 항목별로 나눈다([specialText]).
 *     공휴일 이름의 ` 대체공휴일` 은 위젯에서만 `(대체)` 로 줄여 쓴다(v1.2.4) — 예: `어린이날(대체)`.
 *   · 2행 `tvRight2`: **개인기념일(슬레이트 스카이 `@color/anniv`)** 을 먼저 쓰고, 메모가 있으면
 *     ` · ` 로 이어 **메모(`@color/memo` 회색)** 를 뒤에 붙인다(v1.2.4).
 *     메모만 있는 날은 예전처럼 맨 앞 점 `· ` 으로 시작한다.
 * - 배치 규칙
 *   0. **개인기념일이 있는 날(v1.2.4)** → 1행: 공휴일·절기(있으면, 1행까지) / 2행: `개인기념일 · 메모`.
 *      개인기념일은 늘 **2행 맨 앞**이라 공휴일 이름이 길어도(`부처님오신날(대체) · 부부의 날 · 소만`)
 *      `…` 으로 밀리지 않는다. 메모는 1행으로 올리지 않고 2행 끝에 붙인다.
 *   · A안 규칙(v1.2.1 확정, 개인기념일이 없는 날) — 짧은 메모가 날마다 위아래로 흔들리지 않게 **2행 자리를 기본**으로 쓴다.
 *   1. 공휴일·절기가 있는 날 → 1행: 공휴일·절기 / 2행: `· ` + 메모(여러 건은 ` · ` 로 이음), 메모가 없으면 2행 비움
 *   2. 공휴일·절기 없음 + 메모 1건(12자 이하) → 1행 비움(INVISIBLE) / 2행: `· ` + 메모
 *      → 공휴일이 있는 날의 메모와 **같은 높이(2행)** 에 놓인다(위아래 흔들림 없음)
 *   3. 공휴일·절기 없음 + 메모 2건 이상이거나 1건이 긴 경우(12자 초과) → 1행: `· ` + 첫 메모(긴 메모는 앞줄),
 *      2행: `· ` + 나머지 메모(긴 메모는 뒷줄) → 비어 있던 1행까지 써서 좁은 2칸에서도 메모가 더 보인다
 *   4. 메모도 공휴일·절기도 없음 → 두 줄 모두 비움(INVISIBLE, 줄 높이는 그대로)
 *      — 메모가 없고 공휴일·절기만 있는 날은 1행이 그 두 줄 영역 위쪽 한 줄을 그대로 쓴다(예전과 같다).
 * - 두 줄 높이(16dp · 14dp)가 고정이라 안쪽 글자를 감춰도 **행 내용 높이(16+3+14=33dp)는 늘 같다** —
 *   행 높이가 고정(36dp)이어도 모든 날의 날짜·근무 줄 위치가 정확히 같다(v1.1.7 규칙 유지).
 * - 오늘 행: 둥근 바탕(@drawable/bg_row_today, 8dp)만 — 테두리·왼쪽 강조선 없음(v1.1.6)
 */
internal object WidgetRow {

    private val DOW = arrayOf("일", "월", "화", "수", "목", "금", "토")

    /** 2행 왼쪽 칸과 오른쪽 메모 칸을 가르는 구분 — 메모 여러 건 사이에도 같은 글자를 쓴다. */
    private const val SEPARATOR = " · "

    /** 메모 한 줄에 담기는 글자 수 기준(A안) — 이보다 길면 1행까지 써서 두 줄로 나눠 적는다. */
    private const val MEMO_SHORT_MAX = 12

    /** 메모 줄의 맨 앞 점 — A안은 두 줄 모두 이 점으로 시작한다. */
    private const val MEMO_DOT = "· "

    /** 공휴일 이름의 `대체공휴일` — 위젯에서는 괄호 축약 `(대체)` 로 쓴다(v1.2.4). */
    private const val SUBSTITUTE = "대체공휴일"
    private const val SUBSTITUTE_LABEL = "(대체)"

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

        // ── 오른쪽 칸 두 줄(A안 + v1.2.4 개인기념일) ─────────────────────────────
        val memos = (cell?.memos ?: emptyList()).map { it.trim() }.filter { it.isNotEmpty() }
        val annivs = (cell?.annivs ?: emptyList()).map { it.trim() }.filter { it.isNotEmpty() }
        val special = specialText(context, cell)
        val memoColor = context.getColor(R.color.memo)

        var line1: CharSequence = ""
        var line2: CharSequence = ""
        var shown1 = View.INVISIBLE
        var shown2 = View.INVISIBLE

        if (annivs.isNotEmpty()) {
            // ⓪ 개인기념일이 있는 날(v1.2.4) — 1행은 공휴일·절기, 2행은 `개인기념일 · 메모`.
            //    개인기념일은 늘 2행 맨 앞이라 1행(공휴일)이 아무리 길어도 `…` 으로 밀리지 않고,
            //    메모는 1행으로 올리지 않는다.
            if (special != null) {
                shown1 = View.VISIBLE
                line1 = special
            }
            shown2 = View.VISIBLE
            line2 = annivMemoText(context, annivs, memos, memoColor)
        } else if (special != null) {
            // ① 공휴일·절기가 있는 날 — 1행은 공휴일·절기, 2행은 메모.
            shown1 = View.VISIBLE
            line1 = special
            if (memos.isNotEmpty()) {
                shown2 = View.VISIBLE
                line2 = MEMO_DOT + memos.joinToString(SEPARATOR)
            }
        } else if (memos.size == 1 && memos[0].length <= MEMO_SHORT_MAX) {
            // ② 짧은 메모 1건 — 1행을 비우고 2행에 적는다(공휴일 있는 날의 메모와 같은 높이).
            shown2 = View.VISIBLE
            line2 = MEMO_DOT + memos[0]
        } else if (memos.isNotEmpty()) {
            // ③ 메모가 길거나 여러 건 — 1행·2행 두 줄을 모두 쓴다.
            val (first, second) = splitMemo(memos)
            shown1 = View.VISIBLE
            line1 = MEMO_DOT + first
            if (second.isNotEmpty()) {
                shown2 = View.VISIBLE
                line2 = MEMO_DOT + second
            }
        }
        // ④ 그 밖(공휴일·절기·메모 없음) — 두 줄 모두 INVISIBLE 로 자리만 남긴다.

        views.setTextViewText(R.id.tvRight1, line1)
        views.setTextViewText(R.id.tvRight2, line2)
        views.setViewVisibility(R.id.tvRight1, shown1)
        views.setViewVisibility(R.id.tvRight2, shown2)
        views.setTextColor(R.id.tvRight2, memoColor)

        views.setInt(
            R.id.itemRoot,
            "setBackgroundResource",
            if (isToday) R.drawable.bg_row_today else R.drawable.bg_row_plain
        )
    }

    /**
     * 2행의 글(v1.2.4) — 개인기념일(슬레이트 스카이) 뒤에 메모(회색)를 ` · ` 로 잇는다.
     * - 개인기념일만: `결혼기념일` (전부 슬레이트 스카이)
     * - 개인기념일 + 메모: `결혼기념일 · 저녁 약속` (앞은 슬레이트 스카이, ` · 저녁 약속` 부터 회색)
     * - 메모만: `· ` + 메모 (전부 회색 — 예전 A안 그대로)
     * 두 색이 한 줄에 섞이므로 [SpannableStringBuilder] + [ForegroundColorSpan] 으로 나눈다.
     */
    private fun annivMemoText(
        context: Context,
        annivs: List<String>,
        memos: List<String>,
        memoColor: Int
    ): CharSequence {
        val annivColor = context.getColor(R.color.anniv)
        val sb = SpannableStringBuilder()
        if (annivs.isEmpty()) {
            // 개인기념일이 없으면 예전 A안 그대로 — `· ` + 메모(전부 회색).
            val text = MEMO_DOT + memos.joinToString(SEPARATOR)
            sb.append(text)
            sb.setSpan(ForegroundColorSpan(memoColor), 0, sb.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            return sb
        }
        sb.append(annivs.joinToString(SEPARATOR))
        sb.setSpan(
            ForegroundColorSpan(annivColor),
            0,
            sb.length,
            Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
        )
        if (memos.isNotEmpty()) {
            val start = sb.length
            sb.append(SEPARATOR)
            sb.append(memos.joinToString(SEPARATOR))
            sb.setSpan(
                ForegroundColorSpan(memoColor),
                start,
                sb.length,
                Spanned.SPAN_EXCLUSIVE_EXCLUSIVE
            )
        }
        return sb
    }

    /**
     * 메모를 두 줄로 나눈다(A안 ③).
     * - 2건 이상: 첫 메모가 1행, 나머지를 ` · ` 로 이어 2행
     * - 1건이 긴 경우: 가운데에서 가장 가까운 띄어쓰기에서 자른다 — 단어가 두 줄에 걸치지 않게.
     *   띄어쓰기가 없어 자를 곳이 없으면 앞줄 하나에 다 넣고 뒷줄은 비운다(끝은 `…` 로 줄어든다).
     */
    private fun splitMemo(memos: List<String>): Pair<String, String> {
        if (memos.size >= 2) {
            return memos[0] to memos.drop(1).joinToString(SEPARATOR)
        }
        val text = memos[0]
        val mid = text.length / 2
        for (offset in 0..mid) {
            val right = mid + offset
            if (right < text.length && text[right] == ' ') {
                return text.substring(0, right).trim() to text.substring(right + 1).trim()
            }
            val left = mid - offset
            if (left > 0 && text[left] == ' ') {
                return text.substring(0, left).trim() to text.substring(left + 1).trim()
            }
        }
        return text to ""
    }

    /**
     * 1행의 글 — 공휴일(빨강) 먼저, 그다음 절기·기념일·풍속(노랑)을 ` · ` 로 잇는다.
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
            // v1.2.4 — `어린이날 대체공휴일` → `어린이날(대체)` 로 위젯에서만 줄여 쓴다.
            parts.add(holidayLabel(name))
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

    /**
     * 공휴일 이름의 괄호 축약(v1.2.4) — `어린이날 대체공휴일` → `어린이날(대체)`.
     * - 이름 속 ` 대체공휴일`(공백 + `대체공휴일`)을 `(대체)` 로 바꾼다. 바꿀 곳이 여럿이면 모두 바꾼다.
     * - 이름이 `대체공휴일` **단독**이면 바꾸지 않고 그대로 둔다.
     * - 공백 없이 붙은 이름(`어린이날대체공휴일`)도 끝의 `대체공휴일` 을 `(대체)` 로 줄인다.
     */
    internal fun holidayLabel(name: String): String {
        val text = name.trim()
        if (text.isEmpty() || text == SUBSTITUTE) return text
        val spaced = text.replace(" $SUBSTITUTE", SUBSTITUTE_LABEL)
        if (spaced != text) return spaced
        if (text.endsWith(SUBSTITUTE)) {
            return text.dropLast(SUBSTITUTE.length).trimEnd() + SUBSTITUTE_LABEL
        }
        return text
    }
}
