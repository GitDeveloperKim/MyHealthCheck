package com.example.myapplication01.ui

import androidx.annotation.ColorRes
import androidx.annotation.DrawableRes
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory

/** 운동 부위별 색(그래프와 같은 색)과 대표 그림 */
object CategoryStyle {

    @ColorRes
    fun color(category: ExerciseCategory): Int = when (category) {
        ExerciseCategory.CHEST -> R.color.category_chest
        ExerciseCategory.BACK -> R.color.category_back
        ExerciseCategory.LEG -> R.color.category_leg
        ExerciseCategory.ARM -> R.color.category_arm
        ExerciseCategory.ABS -> R.color.category_abs
        ExerciseCategory.CARDIO -> R.color.category_cardio
    }

    @DrawableRes
    fun icon(category: ExerciseCategory): Int = when (category) {
        ExerciseCategory.CHEST -> R.drawable.ic_muscle_chest_64
        ExerciseCategory.BACK -> R.drawable.ic_muscle_back_64
        ExerciseCategory.LEG -> R.drawable.ic_muscle_quadriceps_64
        ExerciseCategory.ARM -> R.drawable.ic_muscle_biceps_64
        ExerciseCategory.ABS -> R.drawable.ic_muscle_abs_64
        ExerciseCategory.CARDIO -> R.drawable.ic_cardio_64
    }
}
