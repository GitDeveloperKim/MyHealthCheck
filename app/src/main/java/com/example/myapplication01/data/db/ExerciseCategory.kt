package com.example.myapplication01.data.db

import android.content.Context
import androidx.annotation.StringRes
import com.example.myapplication01.R

/**
 * 운동 부위 (+ 유산소). DB 에는 enum 이름(CHEST 등)으로 저장한다.
 * 그래프(부위별 세트 수 · 볼륨 · 시간), 부하 표시, 운동 추천에서 이 단위로 묶는다.
 * [CARDIO] 는 몸 부위가 아니라서 부하 표시 · 오늘의 추천에는 넣지 않는다 ([isBodyPart]).
 */
/** 화면 이름은 [labelRes] (기기 언어) — DB 에는 이름이 아니라 enum 이름을 저장한다 */
enum class ExerciseCategory(@StringRes val labelRes: Int) {
    CHEST(R.string.category_chest),
    BACK(R.string.category_back),
    /** 허벅지(quadriceps) + 엉덩이(glutes) */
    LEG(R.string.category_leg),
    /** 이두(biceps) + 삼두(triceps) */
    ARM(R.string.category_arm),
    ABS(R.string.category_abs),
    /** 유산소 (걷기 · 달리기 등). 세트 · 횟수 대신 시간(분)으로 기록 — 버전 7 */
    CARDIO(R.string.category_cardio);

    /** 화면에 보일 이름 (가슴 / Chest …) */
    fun label(context: Context): String = context.getString(labelRes)

    /** 몸 부위인지 (유산소가 아니면 true) */
    val isBodyPart: Boolean get() = this != CARDIO

    companion object {
        /** 몸 부위만 (부하 표시 · 추천 · 세트 수 · 볼륨 그래프) */
        val BODY_PARTS: List<ExerciseCategory> = values().filter { it.isBodyPart }
    }
}
