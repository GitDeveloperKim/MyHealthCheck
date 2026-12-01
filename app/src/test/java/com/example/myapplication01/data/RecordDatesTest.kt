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
}
