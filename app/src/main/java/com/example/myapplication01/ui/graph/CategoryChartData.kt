package com.example.myapplication01.ui.graph

import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.CategorySetsRow
import com.example.myapplication01.data.db.ExerciseCategory

/**
 * Graph 탭 데이터: x축 점마다 부위별 값(y축 — 세트 수 · 볼륨 kg · 운동 시간 분, [WorkoutMetric]).
 * - 7일 보기: 점 = 하루 ([build])
 * - 30일 보기: 점 = 달력 주(월~일) 하나 ([buildWeekly])
 * 운동하지 않은 날 · 주도 0 으로 채워서 간격이 일정하게 보이게 한다.
 */
data class CategoryChartData(
    /** x축 점의 시작 날짜 (yyyy-MM-dd), 오래된 → 최근. 주별이면 그 주의 시작일(기간 첫 주는 기간 시작일) */
    val dates: List<String>,
    /** 부위별 값. 각 목록의 길이 = dates 길이 */
    val series: Map<ExerciseCategory, List<Int>>,
    /** true 면 점 하나가 한 주 — x축 글자에 "~" 를 붙인다 (12/07~) */
    val weekly: Boolean = false,
    /** y축이 무엇인지 (숫자 표시 방식) */
    val metric: WorkoutMetric = WorkoutMetric.SETS,
) {
    /** 기간 동안 부위별 세트 수 합계 (범례 표시) */
    fun total(category: ExerciseCategory): Int = series[category]?.sum() ?: 0

    val isEmpty: Boolean get() = series.values.all { values -> values.all { it == 0 } }

    val maxValue: Int get() = series.values.maxOfOrNull { it.maxOrNull() ?: 0 } ?: 0

    /** x축 글자: 12/15, 주별이면 12/14~ */
    fun label(i: Int): String = RecordDates.shortLabel(dates[i]) + if (weekly) "~" else ""

    companion object {
        /** endDate 를 포함해 최근 days 일, 하루 = 점 하나 (예: 7일이면 12/09 ~ 12/15) */
        fun build(rows: List<CategorySetsRow>, endDate: String, days: Int, metric: WorkoutMetric = WorkoutMetric.SETS): CategoryChartData {
            require(days > 0)
            val dates = List(days) { RecordDates.plusDays(endDate, it - (days - 1)) }
            return aggregate(rows, dates, bucketOf = dates.withIndex().associate { (i, d) -> d to i }, weekly = false, metric)
        }

        /**
         * endDate 를 포함해 최근 days 일을 달력 주(월요일 시작)로 묶는다. 주 하나 = 점 하나.
         * 기간 첫 주와 이번 주는 기간 안에 든 날만 더한다 (예: 오늘이 화요일이면 이번 주는 월 · 화 2일).
         */
        fun buildWeekly(rows: List<CategorySetsRow>, endDate: String, days: Int, metric: WorkoutMetric = WorkoutMetric.SETS): CategoryChartData {
            require(days > 0)
            val start = RecordDates.plusDays(endDate, -(days - 1))
            val allDates = List(days) { RecordDates.plusDays(start, it) }
            // 날짜 → 그 날이 속한 주의 시작일 (기간 시작보다 앞이면 기간 시작일)
            val weekStartOf = allDates.associateWith { maxOf(RecordDates.mondayOf(it), start) }
            val weekStarts = weekStartOf.values.distinct()
            val weekIndex = weekStarts.withIndex().associate { (i, d) -> d to i }
            val bucketOf = weekStartOf.mapValues { weekIndex.getValue(it.value) }
            return aggregate(rows, weekStarts, bucketOf, weekly = true, metric)
        }

        private fun aggregate(
            rows: List<CategorySetsRow>,
            points: List<String>,
            bucketOf: Map<String, Int>,
            weekly: Boolean,
            metric: WorkoutMetric,
        ): CategoryChartData {
            val series = metric.categories.associateWith { IntArray(points.size) }
            rows.forEach { row ->
                val i = bucketOf[row.date] ?: return@forEach // 기간 밖
                val values = series[row.category] ?: return@forEach // 이 그래프에 없는 부위 (예: 세트 수의 유산소)
                values[i] += row.sets
            }
            return CategoryChartData(points, series.mapValues { it.value.toList() }, weekly, metric)
        }

        /** y축 최댓값: 4칸으로 나눠지는 깔끔한 정수 (최소 4) */
        fun niceMax(max: Int): Int {
            if (max <= 4) return 4
            val step = (max + 3) / 4
            return step * 4
        }
    }
}
