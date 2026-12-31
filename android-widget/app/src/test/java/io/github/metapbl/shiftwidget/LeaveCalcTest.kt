package io.github.metapbl.shiftwidget

import java.io.File
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Test

/** 미니앱과 함께 읽는 표(`tests/leave-cases.json`)로 확인한다. 표는 한 줄에 한 예시다. */
class LeaveCalcTest {

    private fun text(line: String, key: String): String =
        Regex("\"$key\": \"([^\"]*)\"").find(line)!!.groupValues[1]

    private fun number(line: String, key: String): Int =
        Regex("\"$key\": (-?\\d+)").find(line)!!.groupValues[1].toInt()

    @Test
    fun 표의_예시와_같다() {
        val lines = File("../../tests/leave-cases.json").readLines().filter { it.contains("\"hire\"") }
        assertEquals(true, lines.size >= 19)
        for (line in lines) {
            val hire = LocalDate.parse(text(line, "hire"))
            val today = LocalDate.parse(text(line, "today"))
            val basis = if (text(line, "basis") == "jan1") LeaveBasis.JAN1 else LeaveBasis.HIRE
            val year = number(line, "year")
            val used = Regex("\"used\": \\[([^]]*)]").find(line)!!.groupValues[1]
                .split(",").map { it.trim().trim('"') }.filter { it.isNotEmpty() }.map(LocalDate::parse)
            fun usedIn(range: Pair<LocalDate, LocalDate>) = used.count { it in range.first..range.second }

            val before = if (LeaveCalc.needsHireYearUse(hire, basis, year)) {
                usedIn(LeaveCalc.periodRange(hire, basis, hire.year))
            } else {
                0
            }
            val total = LeaveCalc.totalLeave(hire, basis, year, today, before)
            val count = usedIn(LeaveCalc.periodRange(hire, basis, year))
            assertEquals(
                text(line, "name"),
                listOf(number(line, "total"), number(line, "usedCount"), number(line, "left")),
                listOf(total, count, total - count)
            )
        }
    }

    @Test
    fun 연차로_세는_이름() {
        assertEquals(listOf(true, true, false, false), listOf("연차휴가", " 연차 ", "유급휴일", null).map(LeaveCalc::isLeaveShift))
    }

    @Test
    fun 오늘이_속한_주기() {
        val hire = LocalDate.of(2020, 7, 1)
        assertEquals(2025, LeaveCalc.periodYearFor(hire, LeaveBasis.HIRE, LocalDate.of(2026, 6, 30)))
        assertEquals(2026, LeaveCalc.periodYearFor(hire, LeaveBasis.HIRE, LocalDate.of(2026, 7, 1)))
        assertEquals(2026, LeaveCalc.periodYearFor(hire, LeaveBasis.JAN1, LocalDate.of(2026, 6, 30)))
    }
}
