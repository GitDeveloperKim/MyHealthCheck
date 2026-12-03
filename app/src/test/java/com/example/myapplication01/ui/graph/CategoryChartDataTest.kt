package com.example.myapplication01.ui.graph

import com.example.myapplication01.data.db.CategorySetsRow
import com.example.myapplication01.data.db.ExerciseCategory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CategoryChartDataTest {

    @Test
    fun 오늘을_포함한_최근_N일이_x축이다() {
        val data = CategoryChartData.build(emptyList(), endDate = "2026-12-15", days = 7)

        assertEquals(
            listOf("2026-12-09", "2026-12-10", "2026-12-11", "2026-12-12", "2026-12-13", "2026-12-14", "2026-12-15"),
            data.dates,
        )
    }

    @Test
    fun 운동하지_않은_날은_0이고_모든_부위가_있다() {
        val data = CategoryChartData.build(emptyList(), "2026-12-15", 7)

        assertEquals(ExerciseCategory.BODY_PARTS.toSet(), data.series.keys) // 세트 수 그래프에는 유산소가 없다
        data.series.values.forEach { assertEquals(List(7) { 0 }, it) }
        assertTrue(data.isEmpty)
    }

    @Test
    fun 날짜_부위별_세트수가_제자리에_들어간다() {
        val rows = listOf(
            CategorySetsRow("2026-12-15", ExerciseCategory.CHEST, 5),
            CategorySetsRow("2026-12-14", ExerciseCategory.LEG, 4),
            CategorySetsRow("2026-12-09", ExerciseCategory.CHEST, 3),
            CategorySetsRow("2026-12-01", ExerciseCategory.BACK, 9), // 기간 밖
        )

        val data = CategoryChartData.build(rows, "2026-12-15", 7)

        assertEquals(listOf(3, 0, 0, 0, 0, 0, 5), data.series[ExerciseCategory.CHEST])
        assertEquals(listOf(0, 0, 0, 0, 0, 4, 0), data.series[ExerciseCategory.LEG])
        assertEquals(8, data.total(ExerciseCategory.CHEST))
        assertEquals(0, data.total(ExerciseCategory.BACK))
        assertEquals(5, data.maxValue)
        assertFalse(data.isEmpty)
    }

    @Test
    fun 달과_해를_넘는_기간() {
        val data = CategoryChartData.build(emptyList(), "2027-01-02", 30)

        assertEquals(30, data.dates.size)
        assertEquals("2026-12-04", data.dates.first())
        assertEquals("2027-01-02", data.dates.last())
    }

    @Test
    fun y축_최댓값은_4칸으로_나눠지는_정수() {
        assertEquals(4, CategoryChartData.niceMax(0))
        assertEquals(4, CategoryChartData.niceMax(3))
        assertEquals(8, CategoryChartData.niceMax(5))
        assertEquals(12, CategoryChartData.niceMax(9))
        assertEquals(20, CategoryChartData.niceMax(20))
        assertEquals(24, CategoryChartData.niceMax(21))
    }

    // ---------- 30일 보기: 달력 주(월~일)로 묶기 ----------

    @Test
    fun 최근30일을_월요일_시작_주로_묶는다() {
        // 오늘 2026-12-15(화) → 기간 11/16(월) ~ 12/15
        val data = CategoryChartData.buildWeekly(emptyList(), "2026-12-15", 30)

        assertEquals(listOf("2026-11-16", "2026-11-23", "2026-11-30", "2026-12-07", "2026-12-14"), data.dates)
        assertTrue(data.weekly)
        assertEquals("11/16~", data.label(0))
        assertEquals("12/14~", data.label(4))
    }

    @Test
    fun 기간_첫주는_기간_시작일부터() {
        // 오늘 2026-12-17(목) → 기간 시작 11/18(수): 첫 묶음은 11/18 ~ 11/22
        assertEquals(
            listOf("2026-11-18", "2026-11-23", "2026-11-30", "2026-12-07", "2026-12-14"),
            CategoryChartData.buildWeekly(emptyList(), "2026-12-17", 30).dates,
        )
        // 오늘 2026-12-14(월) → 기간 시작 11/15(일): 첫 묶음은 일요일 하루, 이번 주는 월요일 하루 → 6묶음
        assertEquals(
            listOf("2026-11-15", "2026-11-16", "2026-11-23", "2026-11-30", "2026-12-07", "2026-12-14"),
            CategoryChartData.buildWeekly(emptyList(), "2026-12-14", 30).dates,
        )
    }

    @Test
    fun 주별로_세트수를_더한다() {
        val rows = listOf(
            CategorySetsRow("2026-11-30", ExerciseCategory.BACK, 3), // 월
            CategorySetsRow("2026-12-06", ExerciseCategory.BACK, 2), // 같은 주 일요일
            CategorySetsRow("2026-12-07", ExerciseCategory.BACK, 4), // 다음 주 월요일
            CategorySetsRow("2026-12-15", ExerciseCategory.CHEST, 5), // 이번 주
            CategorySetsRow("2026-11-15", ExerciseCategory.CHEST, 9), // 기간 밖
        )

        val data = CategoryChartData.buildWeekly(rows, "2026-12-15", 30)

        assertEquals(listOf(0, 0, 5, 4, 0), data.series[ExerciseCategory.BACK])
        assertEquals(listOf(0, 0, 0, 0, 5), data.series[ExerciseCategory.CHEST])
        assertEquals(9, data.total(ExerciseCategory.BACK))
        assertEquals(5, data.maxValue)
    }

    @Test
    fun 해를_넘는_주() {
        val data = CategoryChartData.buildWeekly(
            listOf(CategorySetsRow("2027-01-02", ExerciseCategory.LEG, 3), CategorySetsRow("2026-12-28", ExerciseCategory.LEG, 1)),
            "2027-01-03", 30,
        )

        assertEquals(listOf("2026-12-05", "2026-12-07", "2026-12-14", "2026-12-21", "2026-12-28"), data.dates)
        assertEquals(4, data.series.getValue(ExerciseCategory.LEG).last())
    }

    @Test
    fun 하루씩_보기는_글자에_물결표가_없다() {
        val data = CategoryChartData.build(emptyList(), "2026-12-15", 7)

        assertFalse(data.weekly)
        assertEquals("12/15", data.label(6))
    }
}
