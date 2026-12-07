package com.example.myapplication01.widget

import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.widget.QuickLogState.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 위젯 상태 규칙: 값 바꾸기 · 타이머(세트 · 휴식) · 기록 만들기 */
class QuickLogStateTest {

    private val owner = "owner"
    private val rest = 60_000L
    private val bench = QuickLogState(ownerId = owner, exerciseId = 1, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST)
    private val running = QuickLogState(ownerId = owner, exerciseId = 9, exerciseName = "달리기", category = ExerciseCategory.CARDIO, met = 8.0, minutes = 30)

    private fun min(m: Int) = m * 60_000L
    private val t0 = 1_000_000_000L

    // ---------- 값 ----------

    @Test
    fun 세트와_횟수는_범위_안에서만_바뀐다() {
        assertEquals(1, bench.copy(sets = 1).changeSets(-1).sets)
        assertEquals(20, bench.copy(sets = 20).changeSets(1).sets)
        assertEquals(4, bench.changeSets(1).sets)
        assertEquals(1, bench.copy(reps = 1).changeReps(-1).reps)
        assertEquals(100, bench.copy(reps = 100).changeReps(1).reps)
    }

    @Test
    fun 무게는_2_5kg_단위이고_2_5_아래는_맨몸() {
        assertEquals(2.5, bench.changeWeight(1).weightKg!!, 0.0)
        assertNull(bench.copy(weightKg = 2.5).changeWeight(-1).weightKg)
        assertNull(bench.changeWeight(-1).weightKg)
        assertEquals(62.5, bench.copy(weightKg = 60.0).changeWeight(1).weightKg!!, 0.0)
        assertEquals(58.5, bench.copy(weightKg = 61.0).changeWeight(-1).weightKg!!, 0.0)
        assertEquals(500.0, bench.copy(weightKg = 500.0).changeWeight(1).weightKg!!, 0.0)
    }

    @Test
    fun 유산소_분은_5분_단위로_맞춘다() {
        assertEquals(35, running.changeMinutes(1).minutes)
        assertEquals(25, running.changeMinutes(-1).minutes)
        assertEquals(30, running.copy(minutes = 32).changeMinutes(-1).minutes)
        assertEquals(5, running.copy(minutes = 1).changeMinutes(1).minutes)
        assertEquals(1, running.copy(minutes = 5).changeMinutes(-1).minutes)
        assertEquals(99, running.copy(minutes = 99).changeMinutes(1).minutes)
    }

    @Test
    fun 값을_바꾸면_저장했어요_표시가_사라진다() {
        assertNull(bench.copy(savedSummary = "벤치프레스 3세트").changeReps(1).savedSummary)
    }

    // ---------- 타이머 없이 입력 ----------

    @Test
    fun 타이머_없이_입력하면_추정_시간으로_기록한다() {
        val r = bench.copy(sets = 3, reps = 10, weightKg = 60.0).toRecord(owner, t0, rest)!!
        assertEquals(3, r.sets)
        assertEquals(10, r.reps)
        assertEquals(60.0, r.weightKg!!, 0.0)
        assertEquals(min(3), r.exerciseMs) // 세트당 1분
        assertEquals(min(2), r.restMs) // 세트 사이 휴식 2번
        assertEquals(t0, r.finishedAt)
        assertEquals(t0 - min(5), r.startedAt)
        assertEquals(1L, r.exerciseId)
        assertEquals("벤치프레스", r.exerciseName)
    }

    @Test
    fun 유산소는_정한_분으로_기록한다() {
        val r = running.toRecord(owner, t0, rest)!!
        assertEquals(1, r.sets)
        assertEquals(0, r.reps)
        assertEquals(min(30), r.exerciseMs)
        assertEquals(0L, r.restMs)
        assertNull(r.weightKg)
        assertEquals(8.0, r.met!!, 0.0)
    }

    @Test
    fun 운동을_고르지_않았거나_로그아웃이면_기록하지_않는다() {
        assertNull(QuickLogState(ownerId = owner).toRecord(owner, t0, rest))
        assertNull(bench.toRecord(null, t0, rest))
    }

    // ---------- 타이머 ----------

    @Test
    fun 세트_운동_휴식을_재고_마지막_세트에서_끝난다() {
        var s = bench.copy(sets = 2, reps = 8).startSet(t0)
        assertEquals(Phase.EXERCISING, s.phase)
        assertEquals(1, s.currentSet)

        s = s.endSet(t0 + 45_000, rest) // 1세트 45초
        assertEquals(Phase.RESTING, s.phase)
        assertEquals(t0 + 45_000 + rest, s.restEndsAt)
        assertFalse(s.isComplete)
        assertEquals(2, s.currentSet)

        s = s.startSet(t0 + 45_000 + 40_000) // 40초만 쉬고 다음 세트
        assertEquals(Phase.EXERCISING, s.phase)
        assertEquals(40_000L, s.restMs)

        s = s.endSet(t0 + 85_000 + 50_000, rest) // 2세트 50초
        assertTrue(s.isComplete)
        val r = s.toRecord(owner, t0 + 135_000, rest)!!
        assertEquals(2, r.sets)
        assertEquals(8, r.reps)
        assertEquals(95_000L, r.exerciseMs)
        assertEquals(40_000L, r.restMs)
        assertEquals(t0, r.startedAt)
    }

    @Test
    fun 휴식은_정한_시간까지만_센다() {
        var s = bench.startSet(t0).endSet(t0 + 30_000, rest)
        s = s.restDone(t0 + 30_000 + rest)
        assertEquals(Phase.READY, s.phase)
        s = s.startSet(t0 + 30_000 + rest + min(5)) // 휴식이 끝나고 5분 뒤에 다음 세트
        assertEquals(rest, s.restMs)
    }

    @Test
    fun 도중에_입력하면_지금_세트까지_끝낸_것으로_본다() {
        val s = bench.copy(sets = 3).startSet(t0).endSet(t0 + 30_000, rest).startSet(t0 + 90_000)
        val r = s.toRecord(owner, t0 + 120_000, rest)!!
        assertEquals(2, r.sets)
        assertEquals(60_000L, r.exerciseMs)
        assertEquals(60_000L, r.restMs)
    }

    @Test
    fun 휴식_중에_입력하면_끝낸_세트만_기록하고_남은_휴식은_뺀다() {
        val s = bench.copy(sets = 3).startSet(t0).endSet(t0 + 30_000, rest)
        val r = s.toRecord(owner, t0 + 50_000, rest)!!
        assertEquals(1, r.sets)
        assertEquals(30_000L, r.exerciseMs)
        assertEquals(0L, r.restMs)
    }

    @Test
    fun 유산소는_한_번_끝내면_완료되고_실제_시간으로_기록한다() {
        val s = running.startSet(t0).endSet(t0 + min(22), rest)
        assertTrue(s.isComplete)
        val r = s.toRecord(owner, t0 + min(22), rest)!!
        assertEquals(1, r.sets)
        assertEquals(min(22), r.exerciseMs)
    }

    @Test
    fun 타이머_중에는_하고_있는_세트보다_적게_줄일_수_없다() {
        val s = bench.copy(sets = 3).startSet(t0).endSet(t0 + 1_000, rest) // 2세트를 기다림
        assertEquals(2, s.changeSets(-1).changeSets(-1).sets)
    }

    @Test
    fun 취소하면_잰_시간은_버리고_값은_남긴다() {
        val s = bench.copy(sets = 4, weightKg = 40.0).startSet(t0).endSet(t0 + 30_000, rest).cancelSession()
        assertEquals(Phase.IDLE, s.phase)
        assertEquals(0, s.doneSets)
        assertEquals(0L, s.exerciseMs)
        assertEquals(4, s.sets)
        assertEquals(40.0, s.weightKg!!, 0.0)
    }

    @Test
    fun 저장한_뒤에는_타이머가_처음으로_돌아가고_요약을_보여준다() {
        val s = bench.startSet(t0).afterSave("벤치프레스 3세트 × 10회")
        assertEquals(Phase.IDLE, s.phase)
        assertEquals("벤치프레스 3세트 × 10회", s.savedSummary)
    }
}
