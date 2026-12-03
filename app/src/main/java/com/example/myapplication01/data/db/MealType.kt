package com.example.myapplication01.data.db

/**
 * 식사 종류 (README 2차 기획 D-1). DB 에는 enum 이름(BREAKFAST 등)으로 저장한다.
 * [shareOfDay]: 입력하지 않은 끼니를 그래프에서 채울 때 하루 권장 섭취량 중 이 끼니 몫 (D-2, 간식은 채우지 않음 = 0).
 */
enum class MealType(val label: String, val shareOfDay: Double) {
    BREAKFAST("아침", 0.30),
    LUNCH("점심", 0.35),
    DINNER("저녁", 0.35),
    SNACK("간식", 0.0);

    companion object {
        /** 지금 시각(0~23시)에 맞는 식사: 5~10시 아침, 11~14시 점심, 17~21시 저녁, 그 외 간식 */
        fun forHour(hour: Int): MealType = when (hour) {
            in 5..10 -> BREAKFAST
            in 11..14 -> LUNCH
            in 17..21 -> DINNER
            else -> SNACK
        }
    }
}

/** 음식을 어떻게 넣었나: 식약처 대표값 목록에서 고름 / 직접 입력 / 사진 인식 후 확인(8단계) */
enum class FoodSource { PRESET, MANUAL, PHOTO }
