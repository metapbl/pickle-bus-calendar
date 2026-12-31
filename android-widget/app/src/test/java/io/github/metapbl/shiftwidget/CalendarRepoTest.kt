package io.github.metapbl.shiftwidget

import java.time.LocalDateTime
import java.time.ZoneId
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
    fun 일정_제목을_근무와_기념일과_메모로_나눈다() {
        val cell = CalendarRepo.DayData()
        cell.holidayNames.add("성탄절")
        listOf(" -오후 ", "-오전", "-", "[기념일] 가상 기념일", "[기념일]", "점심 약속", "점심약속", "성탄절", " ")
            .forEach { CalendarRepo.addTitle(cell, it) }
        assertEquals("오후", cell.shift)
        assertEquals(listOf("가상 기념일"), cell.annivs)
        assertEquals(listOf("점심 약속"), cell.memos)
    }

    @Test
    fun 긴_메모는_가운데와_가까운_띄어쓰기에서_나눈다() {
        assertEquals("가나 다라" to "마바 사아", WidgetRow.splitMemo(listOf("가나 다라 마바 사아")))
        assertEquals("띄어쓰기없는아주긴메모입니다" to "", WidgetRow.splitMemo(listOf("띄어쓰기없는아주긴메모입니다")))
        assertEquals("첫째" to "둘째 · 셋째", WidgetRow.splitMemo(listOf("첫째", "둘째", "셋째")))
    }

    @Test
    fun 다음_자정_알람은_늘_지금보다_뒤다() {
        val zone = ZoneId.of("Asia/Seoul")
        fun at(text: String) = LocalDateTime.parse(text).atZone(zone).toInstant().toEpochMilli()
        val next = { now: String -> MidnightScheduler.nextTriggerAt(at(now), 5_000L, zone) }
        assertEquals(at("2027-01-01T00:00:05"), next("2026-12-31T23:59:59"))
        assertEquals(at("2027-01-01T00:00:05"), next("2027-01-01T00:00:04"))
        assertEquals(at("2027-01-02T00:00:05"), next("2027-01-01T00:00:05"))
    }

    @Test
    fun 내장_이름과_겹치는_표기는_숨긴다() {
        assertEquals(true, hidden("·성탄절", holiday = "성탄절"))
        assertEquals(true, hidden("설날", holiday = "설날 연휴"))
        assertEquals(true, hidden("대체공휴일", holiday = "삼일절 대체공휴일"))
    }
}
