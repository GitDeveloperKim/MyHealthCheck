package com.example.myapplication01.ui.exercise

import android.content.Context
import com.example.myapplication01.R
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.WorkoutRecordEntity

/** 운동 설명 화면의 "내 기록" 한 줄 (이미 있는 workout_record 로 계산) */
object ExerciseHistory {

    /**
     * @param records 그 운동의 기록 (순서 상관없음)
     * @return 예) "마지막: 12/01 (3일 전) · 지금까지 5일 · 최근 3세트 × 10회 · 60kg", 기록이 없으면 null
     *   (맨몸이면 무게 없이, 유산소는 "최근 30분")
     */
    fun summary(context: Context, records: List<WorkoutRecordEntity>, today: String): String? {
        val latest = records.maxWithOrNull(compareBy<WorkoutRecordEntity> { it.startedAt }.thenBy { it.id }) ?: return null
        val days = records.map { it.date }.toSet().size
        val ago = when (val n = RecordDates.daysBetween(latest.date, today)) {
            0 -> context.getString(R.string.history_today)
            1 -> context.getString(R.string.history_yesterday)
            else -> context.resources.getQuantityString(R.plurals.history_days_ago, n, n)
        }
        return context.resources.getQuantityString(
            R.plurals.history_summary, days,
            RecordDates.shortLabel(latest.date), ago, days, WorkoutInputs.recordAmount(context, latest),
        )
    }
}
