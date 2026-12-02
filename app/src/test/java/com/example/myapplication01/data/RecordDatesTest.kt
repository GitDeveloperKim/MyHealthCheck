package com.example.myapplication01.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class RecordDatesTest {

    private val seoul = TimeZone.getTimeZone("Asia/Seoul")
    private val utc = TimeZone.getTimeZone("UTC")

    @Test
    fun 날짜는_yyyy_MM_dd_형식() {
        assertEquals("1970-01-01", RecordDates.of(0L, utc))
    }

    @Test
    fun 기기_시간대의_날짜를_쓴다() {
        // 2026-11-30 15:00 UTC = 2026-12-01 00:00 서울
        val ms = 1_796_050_800_000L
        assertEquals("2026-11-30", RecordDates.of(ms, utc))
        assertEquals("2026-12-01", RecordDates.of(ms, seoul))
        assertEquals("2026-11-30", RecordDates.of(ms - 1, seoul))
    }

    @Test
    fun 문자열_순서가_날짜_순서와_같다() {
        val earlier = RecordDates.of(1_796_050_800_000L - 86_400_000L * 40, seoul)
        val later = RecordDates.of(1_796_050_800_000L, seoul)

        assertTrue(earlier < later)
    }

    @Test
    fun 날짜_더하기_빼기는_달과_해를_넘긴다() {
        assertEquals("2026-12-16", RecordDates.plusDays("2026-12-15", 1))
        assertEquals("2026-12-09", RecordDates.plusDays("2026-12-15", -6))
        assertEquals("2027-01-01", RecordDates.plusDays("2026-12-31", 1))
        assertEquals("2026-11-16", RecordDates.plusDays("2026-12-15", -29))
        assertEquals("2028-02-29", RecordDates.plusDays("2028-02-28", 1))
        assertEquals("2026-03-01", RecordDates.plusDays("2026-02-28", 1))
    }

    @Test
    fun 그래프용_짧은_날짜() {
        assertEquals("12/05", RecordDates.shortLabel("2026-12-05"))
    }

    @Test
    fun 그주의_월요일() {
        assertEquals("2026-12-14", RecordDates.mondayOf("2026-12-15")) // 화
        assertEquals("2026-12-14", RecordDates.mondayOf("2026-12-14")) // 월
        assertEquals("2026-12-14", RecordDates.mondayOf("2026-12-20")) // 일
        assertEquals("2026-12-28", RecordDates.mondayOf("2027-01-03")) // 해 넘김
    }

    @Test
    fun 두_날짜_사이_일수() {
        assertEquals(3, RecordDates.daysBetween("2026-11-29", "2026-12-02"))
        assertEquals(0, RecordDates.daysBetween("2026-12-02", "2026-12-02"))
        assertEquals(1, RecordDates.daysBetween("2026-12-31", "2027-01-01"))
        assertEquals(29, RecordDates.daysBetween("2028-02-01", "2028-03-01")) // 윤년
        assertEquals(-2, RecordDates.daysBetween("2026-12-05", "2026-12-03"))
    }
}
