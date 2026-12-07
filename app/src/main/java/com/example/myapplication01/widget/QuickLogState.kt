package com.example.myapplication01.widget

import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.exercise.WorkoutInputs
import kotlin.math.max
import kotlin.math.min

/**
 * 홈 화면 위젯(빠른 운동 기록) 하나의 상태. 위젯마다 따로 저장한다 ([QuickLogStore]).
 *
 * - 고른 운동 + 세트 · 횟수 · 무게(유산소는 분)
 * - 타이머 진행: [Phase] · 완료 세트 · 실제 운동 / 휴식 시간 (시각은 모두 epoch ms)
 *
 * 화면 · DB 와 상관없는 규칙만 여기 둔다 (값 바꾸기, 세트 시작 / 끝, 휴식, 기록 만들기).
 */
data class QuickLogState(
    /** 이 상태를 만든 계정. 다른 계정으로 로그인하면 처음부터 */
    val ownerId: String? = null,
    val exerciseId: Long? = null,
    val exerciseName: String = "",
    val category: ExerciseCategory? = null,
    val met: Double? = null,
    val sets: Int = DEFAULT_SETS,
    val reps: Int = DEFAULT_REPS,
    /** null = 맨몸 */
    val weightKg: Double? = null,
    val minutes: Int = WorkoutInputs.DEFAULT_CARDIO_MINUTES,
    val phase: Phase = Phase.IDLE,
    /** 끝낸 세트 수 */
    val doneSets: Int = 0,
    /** 끝낸 세트들의 실제 운동 시간 합계 */
    val exerciseMs: Long = 0L,
    /** 실제로 쉰 시간 합계 (세트마다 휴식 시간까지만) */
    val restMs: Long = 0L,
    /** 첫 세트를 시작한 시각 */
    val startedAt: Long = 0L,
    /** 지금 단계(운동 · 휴식)를 시작한 시각 */
    val phaseStartedAt: Long = 0L,
    /** 이번 휴식 시간 */
    val restTargetMs: Long = 0L,
    /** 방금 저장한 기록 요약 (다음에 무언가 누르면 사라짐) */
    val savedSummary: String? = null,
) {
    enum class Phase {
        /** 타이머를 쓰지 않는 중 — [입력하기] 는 추정 시간으로 저장 */
        IDLE,
        /** 세트 운동 중 (시간이 올라감) */
        EXERCISING,
        /** 세트 사이 휴식 (남은 시간이 줄어듦) */
        RESTING,
        /** 휴식이 끝나고 다음 세트 시작을 기다림 */
        READY,
    }

    val isCardio: Boolean get() = category == ExerciseCategory.CARDIO
    val inSession: Boolean get() = phase != Phase.IDLE
    val hasExercise: Boolean get() = exerciseId != null

    /** 지금 하는 세트 번호 (1부터). 휴식 · 대기 중이면 다음 세트 */
    val currentSet: Int get() = if (phase == Phase.EXERCISING) doneSets + 1 else min(doneSets + 1, sets)

    /** 휴식이 끝나는 시각 */
    val restEndsAt: Long get() = phaseStartedAt + restTargetMs

    // ---------- 값 바꾸기 ----------

    /** 세션 중에는 이미 끝냈거나 하고 있는 세트보다 적게 줄일 수 없다 */
    fun changeSets(delta: Int): QuickLogState {
        val floor = max(MIN_SETS, if (inSession) currentSet else MIN_SETS)
        return copy(sets = (sets + delta).coerceIn(floor, MAX_SETS), savedSummary = null)
    }

    fun changeReps(delta: Int): QuickLogState =
        copy(reps = (reps + delta).coerceIn(MIN_REPS, MAX_REPS), savedSummary = null)

    /** 유산소 분: 5분 단위 (1 ↔ 5 ↔ 10 …) */
    fun changeMinutes(delta: Int): QuickLogState {
        val next = if (delta > 0) (minutes / MINUTE_STEP + 1) * MINUTE_STEP else ((minutes - 1) / MINUTE_STEP) * MINUTE_STEP
        return copy(minutes = next.coerceIn(WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES), savedSummary = null)
    }

    /** 무게: 2.5kg 단위. 2.5 아래로 내리면 맨몸, 맨몸에서 올리면 2.5 */
    fun changeWeight(delta: Int): QuickLogState {
        val current = weightKg
        val next = when {
            current == null -> if (delta > 0) WEIGHT_STEP else null
            delta > 0 -> current + WEIGHT_STEP
            current - WEIGHT_STEP < WorkoutInputs.MIN_WEIGHT -> null
            else -> current - WEIGHT_STEP
        }
        return copy(weightKg = next?.coerceAtMost(WorkoutInputs.MAX_WEIGHT)?.let { Math.round(it * 10) / 10.0 }, savedSummary = null)
    }

    fun withWeight(kg: Double?): QuickLogState = copy(weightKg = kg, savedSummary = null)

    // ---------- 타이머 ----------

    /** [⏱ 시작] / [다음 세트]: 새 세트 시작. 휴식 중이면 쉰 만큼만 휴식에 더한다 */
    fun startSet(now: Long): QuickLogState = when (phase) {
        Phase.IDLE -> copy(
            phase = Phase.EXERCISING, doneSets = 0, exerciseMs = 0L, restMs = 0L,
            startedAt = now, phaseStartedAt = now, savedSummary = null,
        )
        Phase.RESTING -> endRest(now).copy(phase = Phase.EXERCISING, phaseStartedAt = now)
        Phase.READY -> copy(phase = Phase.EXERCISING, phaseStartedAt = now)
        Phase.EXERCISING -> this
    }

    /**
     * [세트 끝]: 이 세트의 운동 시간을 더한다. 마지막 세트(유산소는 한 번)면 [isComplete] — [입력하기] 를 기다림
     * (그 사이 횟수 · 무게를 고칠 수 있다), 아니면 [restMs] 동안 휴식.
     */
    fun endSet(now: Long, restTargetMs: Long): QuickLogState {
        if (phase != Phase.EXERCISING) return this
        val done = copy(doneSets = doneSets + 1, exerciseMs = exerciseMs + elapsed(now))
        return if (done.isCardio || done.doneSets >= sets) done.copy(phase = Phase.READY, phaseStartedAt = now)
        else done.copy(phase = Phase.RESTING, phaseStartedAt = now, restTargetMs = restTargetMs)
    }

    /** 정한 세트를 모두 끝냈는지 (= [입력하기] 를 기다림) */
    val isComplete: Boolean get() = inSession && phase != Phase.EXERCISING && (doneSets >= sets || (isCardio && doneSets > 0))

    /** 휴식 시간이 다 됨 (알람) → 다음 세트를 기다린다 */
    fun restDone(now: Long): QuickLogState =
        if (phase == Phase.RESTING) endRest(now).copy(phase = Phase.READY, phaseStartedAt = now) else this

    /** 타이머 취소: 지금까지 잰 것은 버린다 (값 · 운동은 그대로) */
    fun cancelSession(): QuickLogState = copy(
        phase = Phase.IDLE, doneSets = 0, exerciseMs = 0L, restMs = 0L,
        startedAt = 0L, phaseStartedAt = 0L, restTargetMs = 0L, savedSummary = null,
    )

    private fun endRest(now: Long): QuickLogState = copy(restMs = restMs + min(elapsed(now), restTargetMs))

    private fun elapsed(now: Long): Long = (now - phaseStartedAt).coerceAtLeast(0L)

    // ---------- 기록 ----------

    /**
     * [입력하기] 로 저장할 기록. 운동을 고르지 않았거나 로그아웃이면 null.
     * - 타이머를 쓰지 않았으면: 정한 세트 · 횟수 · 무게(유산소는 분)와 **추정 시간**
     *   (세트당 [ESTIMATED_SET_MS] + 세트 사이 휴식 [restTargetMs]) — 지금 끝난 것으로 본다.
     * - 타이머를 썼으면: 실제로 끝낸 세트 수 · 잰 시간. 운동 중이면 지금 세트까지 끝낸 것으로 본다.
     *   한 세트도 끝내지 않았으면 null. 모든 세트를 끝낸 뒤 [입력하기] 를 늦게 눌러도 끝난 시각은 마지막 [세트 끝].
     */
    fun toRecord(ownerId: String?, now: Long, restTargetMs: Long): WorkoutRecordEntity? {
        if (ownerId == null || exerciseId == null || category == null) return null
        val measured = if (phase == Phase.EXERCISING) endSet(now, 0L) else this
        val sets: Int
        val exerciseMs: Long
        val restMs: Long
        val startedAt: Long
        val finishedAt = if (isComplete) phaseStartedAt else now
        if (phase == Phase.IDLE) {
            sets = if (isCardio) 1 else this.sets
            exerciseMs = if (isCardio) minutes * 60_000L else this.sets * ESTIMATED_SET_MS
            restMs = if (isCardio) 0L else (this.sets - 1) * restTargetMs
            startedAt = now - exerciseMs - restMs
        } else {
            if (measured.doneSets == 0) return null
            sets = if (isCardio) 1 else measured.doneSets
            exerciseMs = measured.exerciseMs
            restMs = measured.restMs
            startedAt = this.startedAt
        }
        return WorkoutRecordEntity(
            ownerId = ownerId,
            exerciseId = exerciseId,
            exerciseName = exerciseName,
            category = category,
            date = RecordDates.of(startedAt),
            startedAt = startedAt,
            finishedAt = finishedAt,
            sets = sets,
            reps = if (isCardio) 0 else reps,
            exerciseMs = exerciseMs,
            restMs = restMs,
            weightKg = if (isCardio) null else weightKg,
            met = met,
        )
    }

    /** 저장한 뒤: 타이머는 처음으로, 값 · 운동은 그대로 (같은 운동을 또 넣기 쉽게) */
    fun afterSave(summary: String): QuickLogState = cancelSession().copy(savedSummary = summary)

    companion object {
        const val DEFAULT_SETS = 3
        const val DEFAULT_REPS = 10
        const val MIN_SETS = 1
        const val MAX_SETS = 20
        const val MIN_REPS = 1
        const val MAX_REPS = 100
        const val WEIGHT_STEP = 2.5
        const val MINUTE_STEP = 5

        /** 타이머 없이 넣은 기록의 세트당 운동 시간 (추정) */
        const val ESTIMATED_SET_MS = 60_000L
    }
}
