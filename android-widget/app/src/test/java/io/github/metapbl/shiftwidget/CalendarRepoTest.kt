package io.github.metapbl.shiftwidget

import org.junit.Assert.assertEquals
import org.junit.Test

class CalendarRepoTest {

    private fun hidden(memo: String, holiday: String? = null, special: String? = null): Boolean {
        val cell = CalendarRepo.DayData()
        holiday?.let { cell.holidayNames.add(it) }
        special?.let { cell.specials.add(it) }
        return CalendarRepo.isCoveredByBuiltIn(cell, CalendarRepo.memoKey(memo))
    }

    @Test
    fun 이름에_다른_말을_더_적은_메모는_보인다() {
        assertEquals(false, hidden("동지 팥죽 약속", special = "동지"))
        assertEquals(false, hidden("추석 선물 사기", holiday = "추석"))
        assertEquals(false, hidden("회의", holiday = "국회의원선거일"))
    }

    @Test
    fun 내장_이름과_겹치는_표기는_숨긴다() {
        assertEquals(true, hidden("·성탄절", holiday = "성탄절"))
        assertEquals(true, hidden("설날", holiday = "설날 연휴"))
        assertEquals(true, hidden("대체공휴일", holiday = "삼일절 대체공휴일"))
    }
}
