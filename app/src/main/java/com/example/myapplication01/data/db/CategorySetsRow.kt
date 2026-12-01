package com.example.myapplication01.data.db

/** 그래프용 조회 결과: 그날 그 부위의 완료 세트 수 합계 */
data class CategorySetsRow(
    val date: String,
    val category: ExerciseCategory,
    val sets: Int,
)
