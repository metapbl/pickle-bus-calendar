package io.github.metapbl.shiftwidget

import java.time.DateTimeException
import java.time.LocalDate

/**
 * 연차 계산 — 근로기준법 60조 기준.
 *
 * 연차 주기는 입사일 기념일부터 다음 기념일 전날까지이고, 그 주기의 이름(periodYear)은
 * 기념일이 속한 해다. 부여 일수는 1년 미만 0일, 1년 15일, 이후 2년마다 1일씩 늘어 최대 25일.
 *
 * 미니앱(shift-calendar)의 periodYearFor / totalLeave / periodRange / leaveInfo 와 같은 식이다.
 */
object LeaveCalc {

    private val LEAVE_NAMES = setOf("연차휴가", "연차")

    /** dateISO 가 속한 연차 주기의 periodYear. 기념일 전이면 전년도 주기에 속한다. */
    fun periodYearFor(hire: LocalDate, date: LocalDate): Int {
        var year = date.year
        if (date.isBefore(anniversaryOf(year, hire))) year -= 1
        return year
    }

    /** 그 주기의 부여 연차 일수. */
    fun totalLeave(hire: LocalDate, periodYear: Int): Int {
        val years = periodYear - hire.year
        if (years < 1) return 0
        return minOf(25, 15 + (years - 1) / 2)
    }

    /** 그 주기의 [시작일, 끝일] — 시작은 기념일, 끝은 다음 기념일 하루 전. */
    fun periodRange(hire: LocalDate, periodYear: Int): Pair<LocalDate, LocalDate> {
        val start = anniversaryOf(periodYear, hire)
        val end = anniversaryOf(periodYear + 1, hire).minusDays(1)
        return start to end
    }

    fun isLeaveShift(name: String?): Boolean = name != null && LEAVE_NAMES.contains(name.trim())

    private fun anniversaryOf(year: Int, hire: LocalDate): LocalDate = try {
        LocalDate.of(year, hire.monthValue, hire.dayOfMonth)
    } catch (e: DateTimeException) {
        // 2월 29일 입사 — 윤년이 아닌 해의 기념일은 3월 1일로 본다(미니앱 Date 규칙과 같다).
        LocalDate.of(year, 3, 1)
    }
}
