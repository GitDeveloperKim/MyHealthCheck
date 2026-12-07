package com.example.myapplication01.ui.exercise

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.CategorySetsRow
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.ABS
import com.example.myapplication01.data.db.ExerciseCategory.CARDIO
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.adapter.RecordAdapter
import com.example.myapplication01.ui.graph.CategoryChartData
import com.example.myapplication01.ui.graph.WorkoutMetric
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 운동량: 무게 입력 읽기, 볼륨 · 시간 그래프 값, 기록 한 줄 · 내 기록 글자 (DB 버전 7) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WorkoutAmountTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun record(
        category: ExerciseCategory,
        date: String = "2026-12-15",
        sets: Int = 3,
        reps: Int = 10,
        weightKg: Double? = null,
        minutes: Double = 6.0,
        started: Long = 1,
    ) = WorkoutRecordEntity(
        ownerId = "o", exerciseId = 1, exerciseName = "운동", category = category, date = date,
        startedAt = started, finishedAt = started + 1, sets = sets, reps = reps,
        exerciseMs = (minutes * 60_000).toLong(), restMs = 120_000, weightKg = weightKg,
    )

    // ---------- 무게 입력 ----------

    @Test
    fun 무게_입력_읽기() {
        assertEquals(WorkoutInputs.Weight.Bodyweight, WorkoutInputs.readWeight("  "))
        assertEquals(WorkoutInputs.Weight.Kg(60.0), WorkoutInputs.readWeight("60"))
        assertEquals(WorkoutInputs.Weight.Kg(62.5), WorkoutInputs.readWeight("62.5"))
        assertEquals(WorkoutInputs.Weight.Kg(62.5), WorkoutInputs.readWeight("62,5")) // 쉼표 소수점
        assertEquals(WorkoutInputs.Weight.Kg(0.5), WorkoutInputs.readWeight("0.5"))
        assertEquals(WorkoutInputs.Weight.Invalid, WorkoutInputs.readWeight("0"))
        assertEquals(WorkoutInputs.Weight.Invalid, WorkoutInputs.readWeight("501"))
        assertEquals(WorkoutInputs.Weight.Invalid, WorkoutInputs.readWeight("abc"))
        assertEquals("60", WorkoutInputs.formatKg(60.0))
        assertEquals("62.5", WorkoutInputs.formatKg(62.5))
        assertEquals("1,800", WorkoutInputs.formatVolume(1800.0))
    }

    // ---------- 그래프 값 ----------

    @Test
    fun 세트수는_유산소를_빼고_더한다() {
        val rows = WorkoutMetric.SETS.rows(listOf(record(CHEST), record(CHEST, sets = 2), record(CARDIO, sets = 1, reps = 0, minutes = 30.0)))
        assertEquals(listOf(CategorySetsRow("2026-12-15", CHEST, 5)), rows)
    }

    @Test
    fun 볼륨은_무게를_넣은_운동만_세트x횟수x무게() {
        val rows = WorkoutMetric.VOLUME.rows(
            listOf(
                record(CHEST, weightKg = 60.0), // 3 × 10 × 60 = 1,800
                record(CHEST, sets = 2, reps = 8, weightKg = 62.5), // 1,000
                record(ABS, reps = 20), // 맨몸 → 빠짐
                record(CARDIO, sets = 1, reps = 0, minutes = 30.0), // 유산소 → 빠짐
            )
        )
        assertEquals(listOf(CategorySetsRow("2026-12-15", CHEST, 2800)), rows)
    }

    @Test
    fun 시간은_유산소까지_분으로() {
        val rows = WorkoutMetric.MINUTES.rows(
            listOf(record(CHEST, minutes = 6.0), record(CHEST, minutes = 4.5), record(CARDIO, sets = 1, reps = 0, minutes = 30.0))
        )
        assertEquals(listOf(CategorySetsRow("2026-12-15", CHEST, 11), CategorySetsRow("2026-12-15", CARDIO, 30)), rows)
    }

    @Test
    fun 그래프_선은_세트수_볼륨은_몸부위만_시간은_유산소도() {
        assertEquals(ExerciseCategory.BODY_PARTS.toSet(), CategoryChartData.build(emptyList(), "2026-12-15", 7, WorkoutMetric.SETS).series.keys)
        assertEquals(ExerciseCategory.BODY_PARTS.toSet(), CategoryChartData.build(emptyList(), "2026-12-15", 7, WorkoutMetric.VOLUME).series.keys)
        assertEquals(ExerciseCategory.values().toSet(), CategoryChartData.build(emptyList(), "2026-12-15", 7, WorkoutMetric.MINUTES).series.keys)
    }

    @Test
    fun 볼륨_숫자는_천_이상이면_k() {
        assertEquals("800", WorkoutMetric.VOLUME.format(800))
        assertEquals("1k", WorkoutMetric.VOLUME.format(1000))
        assertEquals("1.8k", WorkoutMetric.VOLUME.format(1800))
        assertEquals("12k", WorkoutMetric.VOLUME.format(12000))
        assertEquals("1800", WorkoutMetric.SETS.format(1800))
    }

    // ---------- 글자 ----------

    @Test
    fun 기록_한줄_무게_맨몸_유산소() {
        assertEquals("3세트 × 10회 · 60kg · 운동 06:00 · 휴식 02:00", RecordAdapter.detail(context, record(CHEST, weightKg = 60.0)))
        assertEquals("3세트 × 20회 · 운동 06:00 · 휴식 02:00", RecordAdapter.detail(context, record(ABS, reps = 20)))
        assertEquals("유산소 · 운동 30:00", RecordAdapter.detail(context, record(CARDIO, sets = 1, reps = 0, minutes = 30.0)))
    }

    @Test
    fun 내기록_요약에_무게와_유산소_분() {
        assertEquals(
            "마지막: 12/15 (오늘) · 지금까지 1일 · 최근 3세트 × 10회 · 62.5kg",
            ExerciseHistory.summary(context, listOf(record(CHEST, weightKg = 62.5)), "2026-12-15"),
        )
        assertEquals(
            "마지막: 12/14 (어제) · 지금까지 1일 · 최근 25분",
            ExerciseHistory.summary(context, listOf(record(CARDIO, date = "2026-12-14", sets = 1, reps = 0, minutes = 25.0)), "2026-12-15"),
        )
    }
}
