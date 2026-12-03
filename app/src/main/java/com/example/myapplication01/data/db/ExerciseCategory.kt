package com.example.myapplication01.data.db

/**
 * 운동 부위 (+ 유산소). DB 에는 enum 이름(CHEST 등)으로 저장한다.
 * 그래프(부위별 세트 수 · 볼륨 · 시간), 부하 표시, 운동 추천에서 이 단위로 묶는다.
 * [CARDIO] 는 몸 부위가 아니라서 부하 표시 · 오늘의 추천에는 넣지 않는다 ([isBodyPart]).
 */
enum class ExerciseCategory(val label: String) {
    CHEST("가슴"),
    BACK("등"),
    /** 허벅지(quadriceps) + 엉덩이(glutes) */
    LEG("다리"),
    /** 이두(biceps) + 삼두(triceps) */
    ARM("팔"),
    ABS("배"),
    /** 유산소 (걷기 · 달리기 등). 세트 · 횟수 대신 시간(분)으로 기록 — 버전 7 */
    CARDIO("유산소");

    /** 몸 부위인지 (유산소가 아니면 true) */
    val isBodyPart: Boolean get() = this != CARDIO

    companion object {
        /** 몸 부위만 (부하 표시 · 추천 · 세트 수 · 볼륨 그래프) */
        val BODY_PARTS: List<ExerciseCategory> = values().filter { it.isBodyPart }
    }
}
