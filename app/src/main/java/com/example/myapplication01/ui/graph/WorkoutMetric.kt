package com.example.myapplication01.ui.graph

import com.example.myapplication01.data.db.CategorySetsRow
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import kotlin.math.roundToInt

/**
 * Graph 탭 운동 그래프의 y축 (위쪽 [세트 수 | 볼륨 | 시간] 으로 고른다).
 * - 세트 수: 부위별 완료 세트 수 (유산소 제외 — 세트가 없는 운동)
 * - 볼륨: 세트 × 횟수 × 무게(kg). **무게를 넣은 운동만** (맨몸 · 유산소 · 무게를 넣기 전 기록은 무게가 없어 빠진다)
 * - 시간: 실제 운동 시간(분, 휴식 제외). 유산소도 함께 (유산소 선이 따로 나온다)
 */
enum class WorkoutMetric {
    SETS,
    VOLUME,
    MINUTES;

    /** 그래프에 선으로 나오는 부위 */
    val categories: List<ExerciseCategory>
        get() = if (this == MINUTES) ExerciseCategory.values().toList() else ExerciseCategory.BODY_PARTS

    /**
     * 기록 → 날짜 · 부위별 값 (같은 날 같은 부위는 더한다).
     * 시간은 날짜 · 부위별로 ms 를 먼저 더한 뒤 분으로 반올림한다.
     */
    fun rows(records: List<WorkoutRecordEntity>): List<CategorySetsRow> {
        val sums = LinkedHashMap<Pair<String, ExerciseCategory>, Double>()
        records.forEach { r ->
            if (r.category !in categories) return@forEach
            val value = when (this) {
                SETS -> r.sets.toDouble()
                VOLUME -> r.volumeKg ?: return@forEach
                MINUTES -> r.exerciseMs / 60_000.0
            }
            val key = r.date to r.category
            sums[key] = (sums[key] ?: 0.0) + value
        }
        return sums.map { (key, v) -> CategorySetsRow(key.first, key.second, v.roundToInt()) }
    }

    /** y축 · 범례 숫자: 볼륨은 1,000 이상이면 1.8k 처럼 짧게 */
    fun format(value: Int): String = when {
        this == VOLUME && value >= 1000 -> {
            val k = value / 1000.0
            if (k >= 10 || k % 1.0 == 0.0) "${k.roundToInt()}k" else String.format(java.util.Locale.US, "%.1fk", k)
        }
        else -> value.toString()
    }
}
