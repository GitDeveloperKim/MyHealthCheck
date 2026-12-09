package com.example.myapplication01.ui.calendar

import android.text.format.DateFormat
import java.text.DateFormatSymbols
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

/**
 * 화면에 보일 날짜 · 요일 · 시각 (기기 언어의 형식을 따른다).
 * 한국어: "일 월 화 …", "12월 10일 (목)", "오후 8:00" / 영어: "Sun Mon Tue …", "Thu, Dec 10", "8:00 PM"
 */
object DisplayDates {

    /** 일요일부터 짧은 요일 이름 7개 (달력 머리줄) */
    fun shortWeekdays(locale: Locale = Locale.getDefault()): List<String> {
        val names = DateFormatSymbols.getInstance(locale).shortWeekdays
        return (Calendar.SUNDAY..Calendar.SATURDAY).map { names[it] }
    }

    /** "2026-12-10" → "12월 10일 (목)" / "Thu, Dec 10" */
    fun monthDayWeekday(date: String, locale: Locale = Locale.getDefault()): String {
        val calendar = Calendar.getInstance().apply {
            clear()
            set(date.substring(0, 4).toInt(), date.substring(5, 7).toInt() - 1, date.substring(8, 10).toInt())
        }
        return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "MMMdEEE"), locale).format(calendar.time)
    }

    /** 20:00 → "오후 8:00" / "8:00 PM" (12시간제) */
    fun time(hour: Int, minute: Int, locale: Locale = Locale.getDefault()): String {
        val calendar = Calendar.getInstance().apply { clear(); set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute) }
        return SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "hm"), locale).format(calendar.time)
    }
}
