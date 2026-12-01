package com.example.myapplication01.data

import java.text.SimpleDateFormat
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
}
