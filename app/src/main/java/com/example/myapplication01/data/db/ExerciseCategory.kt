package com.example.myapplication01.data.db

/**
 * 운동 부위. DB 에는 enum 이름(CHEST 등)으로 저장한다.
 * 그래프(부위별 세트 수), 부하 표시, 운동 추천에서 이 단위로 묶는다.
 */
enum class ExerciseCategory(val label: String) {
    CHEST("가슴"),
    BACK("등"),
    /** 허벅지(quadriceps) + 엉덩이(glutes) */
    LEG("다리"),
    /** 이두(biceps) + 삼두(triceps) */
    ARM("팔"),
    ABS("배"),
}
