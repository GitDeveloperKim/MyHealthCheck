package com.example.myapplication01.data.db

import androidx.room.ColumnInfo

/** 부하 계산용: 그 부위를 운동한 날 */
data class CategoryDateRow(
    val date: String,
    val category: ExerciseCategory,
)

/** 추천용: 부위별 마지막으로 운동한 날 */
data class CategoryLastDateRow(
    val category: ExerciseCategory,
    @ColumnInfo(name = "last_date")
    val lastDate: String,
)
