package com.example.myapplication01.data.energy

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.energy.EnergyCalculator.Body
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 권장 섭취량 · 운동 kcal 추정 (README 2차 기획 E-1) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class EnergyCalculatorTest {

    private val man = Body(age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE)
    private val woman = Body(age = 30, heightCm = 160f, weightKg = 55f, sex = Sex.FEMALE)

    @Test
    fun 기초대사량은_Mifflin_St_Jeor() {
        assertEquals(1648.75, EnergyCalculator.bmr(man), 1e-9) // 700 + 1093.75 − 150 + 5
        assertEquals(1239.0, EnergyCalculator.bmr(woman), 1e-9) // 550 + 1000 − 150 − 161
    }

    @Test
    fun 활동계수는_최근_7일_운동한_날_수로() {
        assertEquals(1.2, EnergyCalculator.activityFactor(0), 0.0)
        assertEquals(1.375, EnergyCalculator.activityFactor(1), 0.0)
        assertEquals(1.375, EnergyCalculator.activityFactor(3), 0.0)
        assertEquals(1.55, EnergyCalculator.activityFactor(4), 0.0)
        assertEquals(1.55, EnergyCalculator.activityFactor(5), 0.0)
        assertEquals(1.725, EnergyCalculator.activityFactor(6), 0.0)
        assertEquals(1.725, EnergyCalculator.activityFactor(7), 0.0)
    }

    @Test
    fun 운동한_날은_그날까지_7일_안에서_날짜별로_센다() {
        val dates = listOf("2026-12-15", "2026-12-15", "2026-12-12", "2026-12-09", "2026-12-08", "2026-12-16")
        assertEquals(3, EnergyCalculator.activeDays(dates, "2026-12-15")) // 12-09 ~ 12-15, 같은 날 두 번은 하루, 12-08 · 12-16 제외
        assertEquals(0, EnergyCalculator.activeDays(emptyList(), "2026-12-15"))
    }

    @Test
    fun 권장섭취량은_10kcal_단위() {
        assertEquals(1980, EnergyCalculator.recommendedIntake(man, 0)) // 1978.5
        assertEquals(2270, EnergyCalculator.recommendedIntake(man, 3)) // README 예시: 약 2,270
        assertEquals(2840, EnergyCalculator.recommendedIntake(man, 6)) // 2844.1
        assertEquals(1490, EnergyCalculator.recommendedIntake(woman, 0)) // 1486.8
    }

    @Test
    fun 끼니_몫은_30_35_35_간식_0() {
        assertEquals(600, EnergyCalculator.mealShare(2000, MealType.BREAKFAST))
        assertEquals(700, EnergyCalculator.mealShare(2000, MealType.LUNCH))
        assertEquals(700, EnergyCalculator.mealShare(2000, MealType.DINNER))
        assertEquals(0, EnergyCalculator.mealShare(2000, MealType.SNACK))
    }

    private fun record(category: ExerciseCategory, minutes: Double) = WorkoutRecordEntity(
        ownerId = "o", exerciseId = null, exerciseName = category.label, category = category, date = "2026-12-15",
        startedAt = 0, finishedAt = 0, sets = 3, reps = 10, exerciseMs = (minutes * 60_000).toLong(), restMs = 600_000,
    )

    @Test
    fun 운동kcal_는_MET_곱하기_몸무게_곱하기_실제_운동시간() {
        assertEquals(70, EnergyCalculator.burnedKcal(listOf(record(ExerciseCategory.CHEST, 12.0)), 70f)) // 5 × 70 × 0.2
        assertEquals(27, EnergyCalculator.burnedKcal(listOf(record(ExerciseCategory.ABS, 6.0)), 70f)) // 3.8 × 70 × 0.1 = 26.6
        assertEquals(132, EnergyCalculator.burnedKcal(
            listOf(record(ExerciseCategory.CHEST, 12.0), record(ExerciseCategory.ABS, 6.0), record(ExerciseCategory.LEG, 6.0)), 70f,
        ))
        assertEquals(0, EnergyCalculator.burnedKcal(emptyList(), 70f)) // 휴식 시간은 세지 않음
    }

    @Test
    fun 신체정보가_없거나_이상하면_계산하지_않는다() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        PreferenceManager.saveUser(context, email = "energy@example.com", name = null, photoUrl = null)
        assertNull(PreferenceManager.getBody(context))

        PreferenceManager.saveProfile(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE)
        assertEquals(man, PreferenceManager.getBody(context))

        PreferenceManager.saveProfile(context, age = 30, heightCm = 175f, weightKg = 0f, sex = Sex.MALE)
        assertNull(PreferenceManager.getBody(context))
        assertFalse(Body(0, 175f, 70f, Sex.MALE).isValid)
        assertTrue(man.isValid)
    }
}
