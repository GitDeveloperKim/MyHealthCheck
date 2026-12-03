package com.example.myapplication01.data.energy

import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.vo.Sex
import kotlin.math.roundToInt

/**
 * 하루 권장 섭취량 · 운동으로 쓴 kcal 추정 (README 2차 기획 E-1). 모두 **추정치**다.
 *
 * - 기초대사량(BMR): Mifflin-St Jeor — 남 10×kg + 6.25×cm − 5×나이 + 5 / 여 … − 161
 * - 권장 섭취량 = BMR × 활동 계수. 활동 계수는 그날까지 최근 7일 중 운동한 날 수로 자동:
 *   0일 1.2 · 1~3일 1.375 · 4~5일 1.55 · 6일 이상 1.725
 * - 운동 kcal ≈ MET × 몸무게(kg) × 실제 운동 시간(시간). 근력 운동 MET 5, 배 운동(크런치 · 플랭크 등) 3.8
 */
object EnergyCalculator {

    data class Body(val age: Int, val heightCm: Float, val weightKg: Float, val sex: Sex) {
        val isValid: Boolean get() = age in 1..120 && heightCm in 50f..250f && weightKg in 20f..300f
    }

    /** 활동 계수를 정할 때 보는 기간 (그날 포함) */
    const val ACTIVITY_WINDOW_DAYS = 7

    fun bmr(body: Body): Double {
        val base = 10 * body.weightKg + 6.25 * body.heightCm - 5 * body.age
        return base + if (body.sex == Sex.FEMALE) -161 else 5
    }

    fun activityFactor(activeDays: Int): Double = when {
        activeDays <= 0 -> 1.2
        activeDays <= 3 -> 1.375
        activeDays <= 5 -> 1.55
        else -> 1.725
    }

    /** date 까지 최근 7일(date 포함) 중 운동한 날 수 */
    fun activeDays(workoutDates: Collection<String>, date: String): Int {
        val from = RecordDates.plusDays(date, -(ACTIVITY_WINDOW_DAYS - 1))
        return workoutDates.filter { it in from..date }.toSet().size
    }

    /** 하루 권장 섭취량 (10 kcal 단위로 반올림) */
    fun recommendedIntake(body: Body, activeDays: Int): Int =
        ((bmr(body) * activityFactor(activeDays)) / 10).roundToInt() * 10

    /** 그 끼니 몫의 권장량 (아침 30 · 점심 35 · 저녁 35 %, 간식 0) — 그래프에서 입력 안 한 끼니 채우기용 */
    fun mealShare(recommended: Int, type: MealType): Int = (recommended * type.shareOfDay).roundToInt()

    fun met(category: ExerciseCategory): Double = if (category == ExerciseCategory.ABS) 3.8 else 5.0

    /** 운동 기록들로 쓴 kcal (실제 운동 시간만, 휴식 제외) */
    fun burnedKcal(records: List<WorkoutRecordEntity>, weightKg: Float): Int =
        records.sumOf { met(it.category) * weightKg * (it.exerciseMs / HOUR_MS) }.roundToInt()

    private const val HOUR_MS = 60.0 * 60 * 1000
}
