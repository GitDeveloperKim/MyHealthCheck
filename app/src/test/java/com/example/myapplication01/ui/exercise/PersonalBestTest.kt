package com.example.myapplication01.ui.exercise

import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.CARDIO
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.WorkoutRecordEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 최고 기록: 무게(같으면 횟수) · 볼륨 · 맨몸 횟수 · 유산소 분 */
@org.junit.runner.RunWith(androidx.test.ext.junit.runners.AndroidJUnit4::class)
@org.robolectric.annotation.Config(sdk = [34])
class PersonalBestTest {

    private val context get() = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()


    private fun record(
        sets: Int = 3,
        reps: Int = 10,
        weightKg: Double? = null,
        category: ExerciseCategory = CHEST,
        minutes: Int = 6,
    ) = WorkoutRecordEntity(
        ownerId = "o", exerciseId = 1, exerciseName = "운동", category = category, date = "2026-12-01",
        startedAt = 1, finishedAt = 2, sets = sets, reps = reps, exerciseMs = minutes * 60_000L, restMs = 0, weightKg = weightKg,
    )

    // ---------- 요약 ----------

    @Test
    fun 기록이_없으면_요약도_없다() {
        assertNull(PersonalBest.summary(context, emptyList()))
    }

    @Test
    fun 무게_요약은_가장_무거운_무게와_가장_큰_볼륨() {
        val records = listOf(
            record(weightKg = 60.0, reps = 10), // 볼륨 1,800
            record(weightKg = 70.0, reps = 5), // 가장 무거움, 볼륨 1,050
            record(weightKg = 70.0, reps = 6, sets = 1), // 같은 무게, 횟수 많음
        )
        assertEquals("최고: 70kg × 6회 · 볼륨 1,800kg", PersonalBest.summary(context, records))
    }

    @Test
    fun 맨몸과_무게가_섞이면_둘_다() {
        assertEquals("최고: 한 세트 20회", PersonalBest.summary(context, listOf(record(reps = 15), record(reps = 20))))
        assertEquals(
            "최고: 10kg × 12회 · 볼륨 360kg · 한 세트 20회",
            PersonalBest.summary(context, listOf(record(reps = 20), record(weightKg = 10.0, reps = 12))),
        )
    }

    @Test
    fun 유산소_요약은_가장_오래_한_분() {
        assertEquals("최고: 45분", PersonalBest.summary(context, listOf(record(1, 0, null, CARDIO, 30), record(1, 0, null, CARDIO, 45))))
    }

    // ---------- 새 기록 ----------

    @Test
    fun 처음_하는_운동은_축하하지_않는다() {
        assertNull(PersonalBest.beaten(context, emptyList(), record(weightKg = 100.0)))
        assertNull(PersonalBest.beaten(context, listOf(record(reps = 30)), record(weightKg = 20.0))) // 무게 넣은 건 처음
    }

    @Test
    fun 더_무겁거나_같은_무게에_더_많이_하면_최고_기록() {
        val before = listOf(record(weightKg = 60.0, reps = 10))
        assertEquals("🏆 최고 기록! 62.5kg × 5회", PersonalBest.beaten(context, before, record(weightKg = 62.5, reps = 5, sets = 1)))
        assertEquals("🏆 최고 기록! 60kg × 11회", PersonalBest.beaten(context, before, record(weightKg = 60.0, reps = 11, sets = 1)))
        assertNull(PersonalBest.beaten(context, before, record(weightKg = 60.0, reps = 10)))
    }

    @Test
    fun 무게는_그대로여도_볼륨이_크면_최고_볼륨() {
        val before = listOf(record(weightKg = 60.0, reps = 10, sets = 3))
        assertEquals("🏆 최고 볼륨! 2,000kg", PersonalBest.beaten(context, before, record(weightKg = 50.0, reps = 10, sets = 4)))
        assertNull(PersonalBest.beaten(context, before, record(weightKg = 50.0, reps = 10, sets = 3)))
    }

    @Test
    fun 맨몸은_한_세트_횟수() {
        val before = listOf(record(reps = 15), record(weightKg = 10.0, reps = 30))
        assertEquals("🏆 최고 기록! 한 세트 16회", PersonalBest.beaten(context, before, record(reps = 16)))
        assertNull(PersonalBest.beaten(context, before, record(reps = 15)))
    }

    @Test
    fun 유산소는_더_오래() {
        val before = listOf(record(1, 0, null, CARDIO, 30))
        assertEquals("🏆 최고 기록! 31분", PersonalBest.beaten(context, before, record(1, 0, null, CARDIO, 31)))
        assertNull(PersonalBest.beaten(context, before, record(1, 0, null, CARDIO, 30)))
    }
}
