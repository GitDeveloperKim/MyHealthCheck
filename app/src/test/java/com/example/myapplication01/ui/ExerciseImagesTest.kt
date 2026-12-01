package com.example.myapplication01.ui

import com.example.myapplication01.R
import com.example.myapplication01.data.db.DefaultExercises
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExerciseImagesTest {

    @Test
    fun 그림이름을_drawable로_바꾼다() {
        assertEquals(R.drawable.ic_muscle_chest_64, ExerciseImages.resolve("ic_muscle_chest_64"))
        assertEquals(R.drawable.ic_muscle_glutes_64, ExerciseImages.resolve("ic_muscle_glutes_64"))
    }

    @Test
    fun 모르는_이름이나_null은_기본그림() {
        assertEquals(ExerciseImages.FALLBACK, ExerciseImages.resolve("no_such_image"))
        assertEquals(ExerciseImages.FALLBACK, ExerciseImages.resolve(null))
    }

    @Test
    fun 모든_기본운동의_그림이름은_실제_그림과_연결된다() {
        DefaultExercises.all.forEach {
            assertNotEquals(it.name, ExerciseImages.FALLBACK, ExerciseImages.resolve(it.imageResName))
        }
    }
}
