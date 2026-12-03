package com.example.myapplication01.data.db

import androidx.room.ColumnInfo

/** 운동별 마지막 기록의 무게 · 운동 시간 — 운동 목록 입력칸을 지난번 값으로 채울 때 */
data class LastSessionRow(
    @ColumnInfo(name = "exercise_id")
    val exerciseId: Long,
    /** null = 지난번에 맨몸으로 함 */
    @ColumnInfo(name = "weight_kg")
    val weightKg: Double?,
    @ColumnInfo(name = "exercise_ms")
    val exerciseMs: Long,
)
