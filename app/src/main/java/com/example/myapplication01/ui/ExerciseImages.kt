package com.example.myapplication01.ui

import androidx.annotation.DrawableRes
import com.example.myapplication01.R
import com.example.myapplication01.data.db.DefaultExercises
import com.example.myapplication01.data.db.ExerciseCategory

/**
 * DB 에 이름으로 저장된 기본 운동 그림(image_res_name)을 실제 drawable 로 바꾼다.
 * getIdentifier 대신 명시적인 표를 써서, 리소스 이름이 바뀌면 컴파일 단계에서 드러나게 한다.
 */
object ExerciseImages {

    private val byName: Map<String, Int> = mapOf(
        "ic_muscle_abs_64" to R.drawable.ic_muscle_abs_64,
        "ic_muscle_back_64" to R.drawable.ic_muscle_back_64,
        "ic_muscle_biceps_64" to R.drawable.ic_muscle_biceps_64,
        "ic_muscle_chest_64" to R.drawable.ic_muscle_chest_64,
        "ic_muscle_glutes_64" to R.drawable.ic_muscle_glutes_64,
        "ic_muscle_quadriceps_64" to R.drawable.ic_muscle_quadriceps_64,
        "ic_muscle_triceps_64" to R.drawable.ic_muscle_triceps_64,
        DefaultExercises.CARDIO_IMAGE to R.drawable.ic_cardio_64,
    )

    /** 사용자가 추가한 운동의 그림: 고른 부위의 대표 그림 이름 */
    fun defaultNameFor(category: ExerciseCategory): String = when (category) {
        ExerciseCategory.CHEST -> "ic_muscle_chest_64"
        ExerciseCategory.BACK -> "ic_muscle_back_64"
        ExerciseCategory.LEG -> "ic_muscle_quadriceps_64"
        ExerciseCategory.ARM -> "ic_muscle_biceps_64"
        ExerciseCategory.ABS -> "ic_muscle_abs_64"
        ExerciseCategory.CARDIO -> DefaultExercises.CARDIO_IMAGE
    }

    /** 모르는 이름이거나 null 이면 기본 그림 */
    @DrawableRes
    fun resolve(name: String?): Int = byName[name] ?: FALLBACK

    @DrawableRes
    val FALLBACK: Int = R.drawable.ic_muscles
}
