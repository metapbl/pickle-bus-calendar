package io.github.metapbl.shiftwidget

import java.time.DateTimeException
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** 연차 기준 — 입사일 또는 1월 1일. */
enum class LeaveBasis { HIRE, JAN1 }

/**
 * 연차 계산 — 근로기준법 60조 기준.
 *
 * 입사일 기준: 주기는 입사일 기념일부터 다음 기념일 전날까지이고, 그 주기의 이름(periodYear)은
 * 기념일이 속한 해다. 1년 미만은 한 달을 채울 때마다 1일(최대 11일), 1년 15일, 이후 2년마다 1일씩 늘어 최대 25일.
 * 1월 1일 기준: 주기는 그해 전체다. 입사한 해는 월 단위 연차, 다음 해는 재직일수 비례(올림)에 월 단위 연차를
 * 더하고 입사한 해에 쓴 일수를 뺀다. 그다음 해 15일, 이후 2년마다 1일씩 늘어 최대 25일.
 *
 * 미니앱(index.html)의 periodYearFor / totalLeave / periodRange / leaveInfo 와 같은 식이다.
 * 두 앱의 테스트가 `tests/leave-cases.json` 표를 함께 읽는다.
 */
object LeaveCalc {

    private val LEAVE_NAMES = setOf("연차휴가", "연차")

    /** dateISO 가 속한 연차 주기의 periodYear. 기념일 전이면 전년도 주기에 속한다. */
    fun periodYearFor(hire: LocalDate, basis: LeaveBasis, date: LocalDate): Int {
        var year = date.year
        if (byJan1(hire, basis)) return year
        if (date.isBefore(anniversaryOf(year, hire))) year -= 1
        return year
    }

    /** 그 주기의 부여 연차 일수. [usedInHireYear] 는 1월 1일 기준에서 입사한 다음 해에만 쓴다. */
    fun totalLeave(
        hire: LocalDate,
        basis: LeaveBasis,
        periodYear: Int,
        today: LocalDate,
        usedInHireYear: Int
    ): Int {
        var years = periodYear - hire.year
        if (years < 0 || hire.isAfter(today)) return 0
        val until = minOf(today, periodRange(hire, basis, periodYear).second)
        if (years == 0) return monthlyLeave(hire, until)
        if (byJan1(hire, basis)) {
            if (years == 1) {
                val worked = ChronoUnit.DAYS.between(hire, LocalDate.of(hire.year + 1, 1, 1)).toInt()
                val inYear = hire.lengthOfYear()
                return (15 * worked + inYear - 1) / inYear + monthlyLeave(hire, until) - usedInHireYear
            }
            years -= 1
        }
        return minOf(25, 15 + (years - 1) / 2)
    }

    /** 1월 1일 기준의 입사 다음 해인지 — 이때만 입사한 해에 쓴 일수를 읽어야 한다. */
    fun needsHireYearUse(hire: LocalDate, basis: LeaveBasis, periodYear: Int): Boolean =
        byJan1(hire, basis) && periodYear == hire.year + 1

    /** 1월 1일 입사자는 두 기준의 결과가 같아야 하므로 입사일 식을 쓴다. */
    private fun byJan1(hire: LocalDate, basis: LeaveBasis): Boolean =
        basis == LeaveBasis.JAN1 && hire.dayOfYear != 1

    /** 입사 1년 미만의 월 단위 연차 — 그 달에 같은 날이 없으면 다음 달 1일에 생긴다. */
    private fun monthlyLeave(hire: LocalDate, until: LocalDate): Int = (1L..11L).count { n ->
        val month = hire.withDayOfMonth(1).plusMonths(n)
        val day = if (hire.dayOfMonth <= month.lengthOfMonth()) month.withDayOfMonth(hire.dayOfMonth) else month.plusMonths(1)
        !day.isAfter(until)
    }

    /** 그 주기의 [시작일, 끝일] — 입사일 기준은 기념일부터 다음 기념일 하루 전, 1월 1일 기준은 그해 전체. */
    fun periodRange(hire: LocalDate, basis: LeaveBasis, periodYear: Int): Pair<LocalDate, LocalDate> {
        if (byJan1(hire, basis)) return LocalDate.of(periodYear, 1, 1) to LocalDate.of(periodYear, 12, 31)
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
