package com.example.myapplication01.ui.exercise

import android.content.Context
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 운동 목록 · 운동 설명 화면의 입력칸 읽기 (무게 · 유산소 분).
 * - 무게: 비우면 맨몸 운동(null). 0.5 ~ 500 kg, 소수 첫째 자리까지.
 * - 유산소: 1 ~ 99분.
 */
object WorkoutInputs {

    const val MIN_WEIGHT = 0.5
    const val MAX_WEIGHT = 500.0
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 99
    const val DEFAULT_CARDIO_MINUTES = 30
    const val MAX_SETS = 99
    const val MAX_REPS = 999

    sealed class Weight {
        /** 비움 = 맨몸 운동 */
        object Bodyweight : Weight()
        data class Kg(val kg: Double) : Weight()
        object Invalid : Weight()
    }

    fun readWeight(text: String): Weight {
        val t = text.trim().replace(',', '.')
        if (t.isEmpty()) return Weight.Bodyweight
        val kg = t.toDoubleOrNull() ?: return Weight.Invalid
        if (kg < MIN_WEIGHT || kg > MAX_WEIGHT) return Weight.Invalid
        return Weight.Kg(Math.round(kg * 10) / 10.0)
    }

    /** 60.0 → "60", 62.5 → "62.5" */
    fun formatKg(kg: Double): String =
        if (kg % 1.0 == 0.0) kg.toLong().toString() else String.format(Locale.US, "%.1f", kg)

    /** 1,800 → "1,800" (볼륨) */
    fun formatVolume(kg: Double): String = String.format(Locale.KOREA, "%,d", Math.round(kg))

    // ---------- 세트 · 횟수 · 분 글자 (기기 언어) ----------

    /** "3세트 × 10회" */
    fun setsReps(context: Context, sets: Int, reps: Int): String = context.getString(R.string.amount_sets_reps, sets, reps)

    /** "30분" */
    fun minutes(context: Context, minutes: Int): String = context.getString(R.string.amount_minutes, minutes)

    /** 기록 한 줄: "3세트 × 10회 · 60kg" (맨몸이면 무게 없이), 유산소 "30분" */
    fun recordAmount(context: Context, record: WorkoutRecordEntity): String = when {
        record.category == ExerciseCategory.CARDIO -> minutes(context, (record.exerciseMs / 60_000.0).roundToInt())
        record.weightKg != null -> context.getString(R.string.amount_sets_reps_weight, record.sets, record.reps, formatKg(record.weightKg))
        else -> setsReps(context, record.sets, record.reps)
    }
}
