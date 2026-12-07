package com.example.myapplication01.ui.calendar

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone

/** 연 · 월 (month 는 1~12) */
data class YearMonth(val year: Int, val month: Int) : Comparable<YearMonth> {
    init {
        require(month in 1..12) { "month: $month" }
    }

    fun plusMonths(n: Int): YearMonth {
        val index = year * 12 + (month - 1) + n
        return YearMonth(Math.floorDiv(index, 12), Math.floorMod(index, 12) + 1)
    }

    override fun compareTo(other: YearMonth): Int = compareValuesBy(this, other, { it.year }, { it.month })

    /** 2026년 12월 / December 2026 (기기 언어) */
    fun title(locale: Locale = Locale.getDefault()): String {
        val pattern = android.text.format.DateFormat.getBestDateTimePattern(locale, "yMMMM")
        val calendar = Calendar.getInstance().apply { clear(); set(year, month - 1, 1) }
        return SimpleDateFormat(pattern, locale).format(calendar.time)
    }

    /** 그 달의 첫날 ~ 마지막 날 (yyyy-MM-dd) — DB 범위 조회용 */
    val firstDate: String get() = date(1)
    val lastDate: String get() = date(lengthOfMonth)

    val lengthOfMonth: Int
        get() = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(year, month - 1, 1) }
            .getActualMaximum(Calendar.DAY_OF_MONTH)

    fun date(day: Int): String = String.format(Locale.US, "%04d-%02d-%02d", year, month, day)

    companion object {
        /** yyyy-MM-dd 가 속한 달 */
        fun of(date: String): YearMonth = YearMonth(date.substring(0, 4).toInt(), date.substring(5, 7).toInt())
    }
}

/**
 * 월별 달력 칸 계산 (일요일 시작).
 * 결과는 7의 배수 길이의 칸 목록이고, 그 달이 아닌 칸은 null.
 */
object MonthCalendar {

    fun cells(ym: YearMonth): List<String?> {
        val first = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { clear(); set(ym.year, ym.month - 1, 1) }
        val leadingBlanks = first.get(Calendar.DAY_OF_WEEK) - Calendar.SUNDAY // 일=0 … 토=6
        val days = ym.lengthOfMonth
        val total = ((leadingBlanks + days + 6) / 7) * 7
        return List(total) { i ->
            val day = i - leadingBlanks + 1
            if (day in 1..days) ym.date(day) else null
        }
    }
}
