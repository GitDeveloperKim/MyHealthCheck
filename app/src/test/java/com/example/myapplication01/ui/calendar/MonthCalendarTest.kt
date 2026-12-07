package com.example.myapplication01.ui.calendar

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@org.robolectric.annotation.Config(sdk = [34])
class MonthCalendarTest {

    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()


    @Test
    fun 달_이동은_해를_넘긴다() {
        assertEquals(YearMonth(2027, 1), YearMonth(2026, 12).plusMonths(1))
        assertEquals(YearMonth(2025, 12), YearMonth(2026, 1).plusMonths(-1))
        assertEquals(YearMonth(2026, 3), YearMonth(2026, 12).plusMonths(-9))
    }

    @Test
    fun 달_비교() {
        assertTrue(YearMonth(2026, 11) < YearMonth(2026, 12))
        assertTrue(YearMonth(2025, 12) < YearMonth(2026, 1))
    }

    @Test
    fun 제목과_첫날_마지막날() {
        val ym = YearMonth(2026, 12)
        assertEquals("2026년 12월", ym.title())
        assertEquals("2026-12-01", ym.firstDate)
        assertEquals("2026-12-31", ym.lastDate)
    }

    @Test
    fun 윤년_2월() {
        assertEquals(29, YearMonth(2028, 2).lengthOfMonth)
        assertEquals(28, YearMonth(2026, 2).lengthOfMonth)
    }

    @Test
    fun 날짜에서_달을_구한다() {
        assertEquals(YearMonth(2026, 12), YearMonth.of("2026-12-15"))
    }

    @Test
    fun 일요일_시작_칸_배치() {
        // 2026-12-01 은 화요일 → 앞에 빈칸 2개 (일, 월)
        val cells = MonthCalendar.cells(YearMonth(2026, 12))

        assertNull(cells[0])
        assertNull(cells[1])
        assertEquals("2026-12-01", cells[2])
        assertEquals("2026-12-31", cells.filterNotNull().last())
        assertEquals(31, cells.count { it != null })
        assertEquals(0, cells.size % 7)
        assertEquals(35, cells.size) // 5주
    }

    @Test
    fun 필요한_주만큼만_칸을_만든다() {
        // 2026-02-01 은 일요일, 28일 → 정확히 4주
        assertEquals(28, MonthCalendar.cells(YearMonth(2026, 2)).size)
        // 2026-08-01 은 토요일, 31일 → 6주
        assertEquals(42, MonthCalendar.cells(YearMonth(2026, 8)).size)
    }
}
