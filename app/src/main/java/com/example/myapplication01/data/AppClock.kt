package com.example.myapplication01.data

import androidx.annotation.VisibleForTesting

/** 현재 시각. 테스트에서 "오늘"을 고정할 때 바꿔 끼운다 */
object AppClock {
    @VisibleForTesting
    var now: () -> Long = System::currentTimeMillis

    /** 오늘 날짜 yyyy-MM-dd (기기 시간대) */
    fun today(): String = RecordDates.of(now())
}
