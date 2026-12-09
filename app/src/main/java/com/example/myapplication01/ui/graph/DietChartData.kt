package com.example.myapplication01.ui.graph

import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.energy.EnergyCalculator
import kotlin.math.ceil
import kotlin.math.roundToInt

/**
 * Graph 탭 식단 그래프 데이터 (README 2차 기획 D-2 · E-3).
 * x축 점마다: 실제로 먹은 kcal(기록) + 입력 안 한 끼니를 채운 kcal + 그날 권장 섭취량 + 운동 소모 kcal.
 *
 * 입력 안 한 끼니 채우기 규칙
 * - 아침 · 점심 · 저녁 중 **입력도 "안 먹음"도 없는 끼니**를 그 끼니 몫 권장량(30 · 35 · 35 %)으로 채운다. 간식은 채우지 않는다.
 * - **오늘은 채우지 않는다** (아직 먹을 끼니가 남아 있음). 어제까지만.
 * - **처음 식단을 기록한 날 전**은 채우지 않는다 (앱으로 식단을 쓰기 전이라 전부 가짜 막대가 되므로).
 * - 신체 정보가 없으면 권장량을 알 수 없어 채우지 않는다.
 *
 * 30일 보기는 달력 주(월~일)로 묶어 **하루 평균**을 보여준다 (운동 그래프와 같은 주 구분).
 */
data class DietChartData(
    /** x축 점의 시작 날짜, 오래된 → 최근 */
    val dates: List<String>,
    /** 실제로 기록한 kcal (주별이면 하루 평균) */
    val actual: List<Int>,
    /** 입력 안 한 끼니를 권장량으로 채운 kcal (주별이면 하루 평균) */
    val filled: List<Int>,
    /** 그날 권장 섭취량 (신체 정보가 없으면 null, 주별이면 평균) */
    val recommended: List<Int?>,
    /** 운동으로 쓴 kcal (주별이면 하루 평균) */
    val burned: List<Int>,
    val weekly: Boolean = false,
    /** 기간 안에서 권장량으로 채운 끼니 수 */
    val filledMeals: Int = 0,
    /** 기간 안에서 식단을 하나라도 기록한 날의 하루 평균 kcal (기록한 날이 없으면 null) */
    val recordedDayAverage: Int? = null,
) {
    val isEmpty: Boolean get() = actual.all { it == 0 } && filled.all { it == 0 } && recordedDayAverage == null

    fun maxValue(includeBurned: Boolean): Int = dates.indices.maxOfOrNull { i ->
        maxOf(actual[i] + filled[i], recommended[i] ?: 0, if (includeBurned) burned[i] else 0)
    } ?: 0

    fun label(i: Int): String = RecordDates.shortLabel(dates[i]) + if (weekly) "~" else ""

    companion object {
        /** 그날 하루 값 */
        data class Day(val actual: Int, val filled: Int, val filledMeals: Int, val recommended: Int?, val burned: Int, val recorded: Boolean)

        /** 끼니 몫으로 채우는 끼니 */
        private val FILLED_TYPES = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER)

        /**
         * 하루 계산.
         * @param meals 그날의 식사들
         * @param workoutDates 운동한 날들 (활동 계수용, 그날 이전 6일 포함)
         */
        fun day(
            date: String,
            today: String,
            meals: List<MealWithItems>,
            workoutDates: Collection<String>,
            records: List<WorkoutRecordEntity>,
            body: EnergyCalculator.Body?,
            firstDietDate: String?,
        ): Day {
            val recommended = body?.let { EnergyCalculator.recommendedIntake(it, EnergyCalculator.activeDays(workoutDates, date)) }
            val entered = meals.map { it.meal.mealType }.toSet()
            val fill = recommended != null && date < today && firstDietDate != null && date >= firstDietDate
            val missing = if (fill) FILLED_TYPES.filter { it !in entered } else emptyList()
            return Day(
                actual = meals.sumOf { it.kcal },
                filled = missing.sumOf { EnergyCalculator.mealShare(recommended!!, it) },
                filledMeals = missing.size,
                recommended = recommended,
                burned = if (body == null) 0 else EnergyCalculator.burnedKcal(records, body.weightKg),
                recorded = meals.isNotEmpty(),
            )
        }

        /**
         * endDate(오늘)를 포함한 최근 days 일. weekly 면 달력 주로 묶어 하루 평균.
         * @param meals 기간 안의 식사들
         * @param workoutDates 기간 시작 6일 전부터의 운동한 날들 (활동 계수)
         * @param records 기간 안의 운동 기록 (운동 소모 kcal)
         */
        fun build(
            endDate: String,
            days: Int,
            weekly: Boolean,
            meals: List<MealWithItems>,
            workoutDates: Collection<String>,
            records: List<WorkoutRecordEntity>,
            body: EnergyCalculator.Body?,
            firstDietDate: String?,
        ): DietChartData {
            require(days > 0)
            val start = RecordDates.plusDays(endDate, -(days - 1))
            val allDates = List(days) { RecordDates.plusDays(start, it) }
            val mealsByDate = meals.groupBy { it.meal.date }
            val recordsByDate = records.groupBy { it.date }
            val perDay = allDates.map { d ->
                day(d, endDate, mealsByDate[d].orEmpty(), workoutDates, recordsByDate[d].orEmpty(), body, firstDietDate)
            }
            val recordedDays = perDay.filter { it.recorded }
            val recordedAverage = if (recordedDays.isEmpty()) null else recordedDays.map { it.actual }.average().roundToInt()

            // 점 묶기: 7일 = 하루씩, 30일 = 달력 주(월요일 시작, 기간 첫 주는 기간 시작일부터)
            val groups: List<Pair<String, List<Day>>> = if (!weekly) {
                allDates.zip(perDay).map { (d, v) -> d to listOf(v) }
            } else {
                allDates.zip(perDay)
                    .groupBy { (d, _) -> maxOf(RecordDates.mondayOf(d), start) }
                    .map { (weekStart, list) -> weekStart to list.map { it.second } }
            }
            fun avg(list: List<Day>, f: (Day) -> Int) = (list.sumOf(f).toDouble() / list.size).roundToInt()
            return DietChartData(
                dates = groups.map { it.first },
                actual = groups.map { avg(it.second) { d -> d.actual } },
                filled = groups.map { avg(it.second) { d -> d.filled } },
                recommended = groups.map { (_, list) ->
                    val known = list.mapNotNull { it.recommended }
                    if (known.isEmpty()) null else known.average().roundToInt()
                },
                burned = groups.map { avg(it.second) { d -> d.burned } },
                weekly = weekly,
                filledMeals = perDay.sumOf { it.filledMeals },
                recordedDayAverage = recordedAverage,
            )
        }

        /** y축 최댓값: 4칸으로 나눠지는 100 kcal 단위 (기록이 없으면 2,000) */
        fun niceMax(max: Int): Int {
            if (max <= 0) return 2000
            val step = ceil(max / 4.0 / 100).toInt() * 100
            return step * 4
        }
    }
}
