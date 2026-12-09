package com.example.myapplication01.data.load

import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.ABS
import com.example.myapplication01.data.db.ExerciseCategory.ARM
import com.example.myapplication01.data.db.ExerciseCategory.BACK
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.ExerciseCategory.LEG
import com.example.myapplication01.data.db.ExerciseEntity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class TrainingAdvisorTest {

    private val today = "2026-12-15"

    private fun streaks(vararg trained: Pair<ExerciseCategory, List<String>>) =
        TrainingLoad.streaks(trained.associate { it.first to it.second.toSet() }, today)

    // ---------- 연속 운동일 (오늘 제외, 어제부터) ----------

    @Test
    fun 어제만_운동했으면_1일_노랑() {
        val s = streaks(CHEST to listOf("2026-12-14"))

        assertEquals(1, s[CHEST])
        assertEquals(LoadLevel.YELLOW, LoadLevel.of(s.getValue(CHEST)))
    }

    @Test
    fun 어제_그제_연속이면_2일_주황() {
        assertEquals(2, streaks(CHEST to listOf("2026-12-14", "2026-12-13"))[CHEST])
        assertEquals(LoadLevel.ORANGE, LoadLevel.of(2))
    }

    @Test
    fun 사흘_이상_연속이면_빨강() {
        val s = streaks(CHEST to listOf("2026-12-14", "2026-12-13", "2026-12-12", "2026-12-11", "2026-12-10"))

        assertEquals(5, s[CHEST])
        assertEquals(LoadLevel.RED, LoadLevel.of(3))
        assertEquals(LoadLevel.RED, LoadLevel.of(5))
    }

    @Test
    fun 오늘_한_운동은_세지_않는다() {
        assertEquals(0, streaks(CHEST to listOf("2026-12-15"))[CHEST])
        assertEquals(1, streaks(CHEST to listOf("2026-12-15", "2026-12-14"))[CHEST])
    }

    @Test
    fun 어제_쉬었으면_그전_연속은_세지_않는다() {
        assertEquals(0, streaks(CHEST to listOf("2026-12-13", "2026-12-12", "2026-12-11"))[CHEST])
    }

    @Test
    fun 중간에_하루라도_쉬면_거기서_끊긴다() {
        assertEquals(1, streaks(CHEST to listOf("2026-12-14", "2026-12-12", "2026-12-11"))[CHEST])
    }

    @Test
    fun 달을_넘겨_센다() {
        assertEquals(3, TrainingLoad.streaks(mapOf(ARM to setOf("2026-11-30", "2026-11-29", "2026-11-28")), "2026-12-01")[ARM])
    }

    @Test
    fun 기록이_없는_부위도_0으로_나온다() {
        val s = streaks()

        assertEquals(ExerciseCategory.BODY_PARTS.toSet(), s.keys) // 유산소는 부하를 세지 않는다
        assertTrue(s.values.all { it == 0 })
        assertTrue(TrainingLoad.levels(s).values.all { it == LoadLevel.NONE })
    }

    // ---------- 오늘의 추천 ----------

    private var nextId = 1L
    private fun exercise(name: String, category: ExerciseCategory) =
        ExerciseEntity(id = nextId++, name = name, category = category)

    private val exercises = listOf(
        exercise("벤치프레스", CHEST),
        exercise("스쿼트", LEG),
        exercise("데드리프트", BACK),
        exercise("렛풀다운", BACK),
        exercise("아령들기", ARM),
        exercise("크런치", ABS),
        exercise("플랭크", ABS),
    )

    private fun zero() = ExerciseCategory.values().associateWith { 0 }

    @Test
    fun 주황_빨강_부위는_추천하지_않고_휴식을_안내한다() {
        val s = zero() + mapOf(CHEST to 2, LEG to 4, ARM to 1)
        val last = mapOf(CHEST to "2026-12-14", LEG to "2026-12-14", ARM to "2026-12-14", BACK to "2026-12-10", ABS to "2026-12-01")

        val rec = Recommender.recommend(s, last, emptySet(), exercises, Random(1))

        assertEquals(mapOf(CHEST to 2, LEG to 4), rec.needRest)
        assertEquals(ABS, rec.exercise!!.category) // 가장 오래 쉰 부위
    }

    @Test
    fun 노랑_부위는_추천될수있다() {
        val s = zero() + mapOf(ARM to 1)
        val last = ExerciseCategory.values().associateWith { "2026-12-14" } + mapOf(ARM to "2026-12-01")

        assertEquals(ARM, Recommender.recommend(s, last, emptySet(), exercises, Random(1)).exercise!!.category)
    }

    @Test
    fun 오늘_이미_한_부위는_추천하지_않는다() {
        // 다리 · 팔 · 등 · 배는 오늘 했고, 가슴은 어제 했다 → 가장 오래 쉰 부위는 아니지만 오늘 안 한 건 가슴뿐
        val last = mapOf(CHEST to "2026-12-14", LEG to "2026-12-15", ARM to "2026-12-15", BACK to "2026-12-15", ABS to "2026-12-15")
        val doneToday = setOf(LEG, ARM, BACK, ABS)

        repeat(20) { seed ->
            assertEquals(CHEST, Recommender.recommend(zero(), last, doneToday, exercises, Random(seed)).exercise!!.category)
        }
        // 다섯 부위를 오늘 모두 했으면 추천 없음(휴식)
        assertNull(Recommender.recommend(zero(), last, ExerciseCategory.values().toSet(), exercises, Random(1)).exercise)
    }

    @Test
    fun 한번도_안한_부위가_가장_먼저() {
        val last = mapOf(CHEST to "2026-01-01", LEG to "2026-01-01", ARM to "2026-01-01", ABS to "2026-01-01")

        repeat(20) { seed ->
            assertEquals(BACK, Recommender.recommend(zero(), last, emptySet(), exercises, Random(seed)).exercise!!.category)
        }
    }

    @Test
    fun 마지막으로_운동한지_가장_오래된_부위() {
        val last = mapOf(CHEST to "2026-12-14", LEG to "2026-12-01", ARM to "2026-12-10", BACK to "2026-12-12", ABS to "2026-12-13")

        assertEquals(LEG, Recommender.recommend(zero(), last, emptySet(), exercises, Random(7)).exercise!!.category)
    }

    @Test
    fun 그_부위_운동중에서_랜덤으로_고른다() {
        val last = mapOf(CHEST to "2026-12-14", LEG to "2026-12-14", ARM to "2026-12-14", ABS to "2026-12-14") // 등이 한 번도 안 함

        val picked = (0 until 50).map { Recommender.recommend(zero(), last, emptySet(), exercises, Random(it)).exercise!!.name }.toSet()

        assertEquals(setOf("데드리프트", "렛풀다운"), picked)
    }

    @Test
    fun 오래된_정도가_같으면_부위도_랜덤() {
        val picked = (0 until 50).map { Recommender.recommend(zero(), emptyMap(), emptySet(), exercises, Random(it)).exercise!!.category }.toSet()

        assertTrue(picked.size > 1)
    }

    @Test
    fun 그_부위에_운동이_없으면_다음_부위() {
        val last = mapOf(CHEST to "2026-12-14", LEG to "2026-12-14", ARM to "2026-12-14", ABS to "2026-12-10")
        val noBack = exercises.filter { it.category != BACK }

        assertEquals(ABS, Recommender.recommend(zero(), last, emptySet(), noBack, Random(1)).exercise!!.category)
    }

    @Test
    fun 다_쉬어야하면_휴식_추천() {
        val s = ExerciseCategory.values().associateWith { 3 }

        val rec = Recommender.recommend(s, emptyMap(), emptySet(), exercises, Random(1))

        assertNull(rec.exercise)
        assertEquals(5, rec.needRest.size)
    }

    @Test
    fun 같은날_같은계정이면_추천이_같다() {
        val a = Recommender.recommend(zero(), emptyMap(), emptySet(), exercises, Recommender.dailyRandom("owner", today))
        val b = Recommender.recommend(zero(), emptyMap(), emptySet(), exercises, Recommender.dailyRandom("owner", today))

        assertEquals(a, b)
    }
}
