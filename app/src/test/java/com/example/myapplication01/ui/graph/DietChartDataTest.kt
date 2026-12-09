package com.example.myapplication01.ui.graph

import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.db.MealEntity
import com.example.myapplication01.data.db.MealItemEntity
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.energy.EnergyCalculator.Body
import com.example.myapplication01.vo.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 식단 그래프: 입력 안 한 끼니 채우기 규칙 · 권장량 · 주별 평균 (README 2차 기획 D-2 · E-3) */
class DietChartDataTest {

    private val man = Body(30, 175f, 70f, Sex.MALE) // 운동 안 한 주 권장 1,980 → 아침 594 · 점심 693 · 저녁 693
    private val today = "2026-12-15"
    private var nextId = 1L

    private fun meal(date: String, type: MealType, kcal: Int = 0, skipped: Boolean = false): MealWithItems {
        val id = nextId++
        val items = if (kcal > 0) listOf(MealItemEntity(id = id, mealId = id, name = "음식", kcal = kcal, source = FoodSource.MANUAL)) else emptyList()
        return MealWithItems(MealEntity(id = id, ownerId = "o", date = date, mealType = type, skipped = skipped), items)
    }

    private fun workout(date: String, minutes: Int) = WorkoutRecordEntity(
        ownerId = "o", exerciseId = null, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = date,
        startedAt = 0, finishedAt = 0, sets = 3, reps = 10, exerciseMs = minutes * 60_000L, restMs = 0,
    )

    /** 12-09 ~ 12-15, 처음 기록 12-11 */
    private fun week(body: Body? = man): DietChartData {
        val meals = listOf(
            meal("2026-12-11", MealType.BREAKFAST, skipped = true), // 안 먹음 → 0, 채우지 않음
            meal("2026-12-11", MealType.LUNCH, 600),                 // 저녁 미입력 → 693
            // 12-12: 아무것도 없음 → 아침 · 점심 · 저녁 모두 채움
            meal("2026-12-13", MealType.SNACK, 200),                 // 간식만 → 세 끼 채움
            meal("2026-12-14", MealType.BREAKFAST, 500),
            meal("2026-12-14", MealType.LUNCH, 500),
            meal("2026-12-14", MealType.DINNER, 500),
            // 12-15(오늘): 비어 있어도 채우지 않음
        )
        val records = listOf(workout("2026-12-14", 12))
        return DietChartData.build(today, 7, false, meals, records.map { it.date }, records, body, firstDietDate = "2026-12-11")
    }

    @Test
    fun 입력_안_한_끼니만_끼니_몫_권장량으로_채운다() {
        val data = week()

        assertEquals(listOf("2026-12-09", "2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13", "2026-12-14", "2026-12-15"), data.dates)
        assertEquals(listOf(0, 0, 600, 0, 200, 1500, 0), data.actual)
        assertEquals(listOf(0, 0, 693, 1980, 1980, 0, 0), data.filled)
        assertEquals(7, data.filledMeals) // 12-11 저녁 1 + 12-12 세 끼 + 12-13 세 끼
    }

    @Test
    fun 처음_기록_전과_오늘은_채우지_않는다() {
        val data = week()
        assertEquals(0, data.filled[0]) // 12-09: 처음 기록(12-11) 전
        assertEquals(0, data.filled[1])
        assertEquals(0, data.filled[6]) // 오늘
    }

    @Test
    fun 권장량은_그날까지_7일_운동으로_정하고_운동_소모도_계산한다() {
        val data = week()
        assertEquals(listOf(1980, 1980, 1980, 1980, 1980, 2270, 2270), data.recommended) // 12-14 운동 → 12-14부터 × 1.375
        assertEquals(listOf(0, 0, 0, 0, 0, 70, 0), data.burned) // 5 MET × 70kg × 0.2시간
    }

    @Test
    fun 기록한_날_평균은_기록이_있는_날만() {
        assertEquals(767, week().recordedDayAverage) // (600 + 200 + 1500) / 3 — 안 먹음만 있어도 기록한 날
        val none = DietChartData.build(today, 7, false, emptyList(), emptyList(), emptyList(), man, null)
        assertNull(none.recordedDayAverage)
        assertTrue(none.isEmpty)
        assertTrue(none.filled.all { it == 0 }) // 한 번도 기록하지 않았으면 채우지 않음
    }

    @Test
    fun 신체정보가_없으면_권장량도_채우기도_없다() {
        val data = week(body = null)
        assertTrue(data.recommended.all { it == null })
        assertTrue(data.filled.all { it == 0 })
        assertEquals(0, data.filledMeals)
        assertEquals(listOf(0, 0, 600, 0, 200, 1500, 0), data.actual)
        assertFalse(data.isEmpty)
    }

    @Test
    fun 주별_보기는_하루_평균() {
        val meals = listOf(meal("2026-12-14", MealType.LUNCH, 1000)) // 월요일, 처음 기록
        val data = DietChartData.build(today, 30, true, meals, emptyList(), emptyList(), man, "2026-12-14")

        assertEquals("2026-11-16", data.dates.first()) // 기간 시작
        assertEquals("2026-12-14", data.dates.last()) // 이번 주 월요일
        assertEquals(500, data.actual.last()) // 월 1,000 + 화(오늘) 0 → 하루 평균 500
        assertEquals(644, data.filled.last()) // 월요일 아침 594 + 저녁 693 = 1,287, 화요일(오늘) 0 → 2일 평균 643.5
    }

    @Test
    fun y축_최댓값() {
        assertEquals(2000, DietChartData.niceMax(0))
        assertEquals(2400, DietChartData.niceMax(2300))
        assertEquals(400, DietChartData.niceMax(350))
        assertEquals("1.5k", DietBarChartView.shortKcal(1500))
        assertEquals("2k", DietBarChartView.shortKcal(2000))
        assertEquals("800", DietBarChartView.shortKcal(800))
    }
}
