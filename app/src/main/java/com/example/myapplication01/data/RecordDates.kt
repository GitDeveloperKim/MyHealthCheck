package com.example.myapplication01.data

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 기록의 date 컬럼(yyyy-MM-dd) 형식.
 * 문자열로 저장해서 날짜별 묶기(달력, 그래프, 부하 계산)를 단순하게 하고,
 * 사전순 = 날짜순이라 범위 조회(BETWEEN)도 그대로 된다.
 * (minSdk 23 이라 java.time 대신 SimpleDateFormat 사용)
 */
object RecordDates {

    /** epoch ms → 그 시각의 날짜 (기본: 기기 시간대) */
    fun of(epochMs: Long, timeZone: TimeZone = TimeZone.getDefault()): String =
        SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { this.timeZone = timeZone }.format(Date(epochMs))

    /** yyyy-MM-dd 에 days 일을 더한 날짜 (음수면 이전). 시간대와 무관한 달력 계산 */
    fun plusDays(date: String, days: Int): String {
        val utc = TimeZone.getTimeZone("UTC")
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc; isLenient = false }
        val calendar = Calendar.getInstance(utc).apply {
            time = format.parse(date) ?: throw IllegalArgumentException("날짜 형식: $date")
            add(Calendar.DAY_OF_MONTH, days)
        }
        return format.format(calendar.time)
    }

    /** from → to 까지 며칠 (to 가 더 이후면 양수). 예) 11-29 → 12-02 = 3 */
    fun daysBetween(from: String, to: String): Int {
        val utc = TimeZone.getTimeZone("UTC")
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc; isLenient = false }
        val a = format.parse(from) ?: throw IllegalArgumentException("날짜 형식: $from")
        val b = format.parse(to) ?: throw IllegalArgumentException("날짜 형식: $to")
        return ((b.time - a.time) / DAY_MS).toInt()
    }

    private const val DAY_MS = 24L * 60 * 60 * 1000

    /** 그 날짜가 속한 주(월요일 시작)의 월요일 */
    fun mondayOf(date: String): String {
        val utc = TimeZone.getTimeZone("UTC")
        val format = SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { timeZone = utc; isLenient = false }
        val calendar = Calendar.getInstance(utc).apply { time = format.parse(date) ?: throw IllegalArgumentException("날짜 형식: $date") }
        val daysSinceMonday = (calendar.get(Calendar.DAY_OF_WEEK) - Calendar.MONDAY + 7) % 7
        return plusDays(date, -daysSinceMonday)
    }

    /** 2026-12-15 → 12/15 (그래프 x축) */
    fun shortLabel(date: String): String = "${date.substring(5, 7)}/${date.substring(8, 10)}"
}
