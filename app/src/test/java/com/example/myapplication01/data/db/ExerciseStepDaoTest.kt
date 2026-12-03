package com.example.myapplication01.data.db

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 내 운동 방법 단계 · 운동 설명 컬럼 (DB 버전 5) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExerciseStepDaoTest {

    private lateinit var db: AppDatabase
    private val steps get() = db.exerciseStepDao()
    private val exercises get() = db.exerciseDao()

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(ApplicationProvider.getApplicationContext<Context>(), synchronous = true)
    }

    @After
    fun tearDown() = db.close()

    private fun custom(): Long = runBlocking {
        exercises.insert(ExerciseEntity(ownerId = "user-a", name = "레그프레스", category = ExerciseCategory.LEG))
    }

    @Test
    fun 단계는_번호순으로_돌려준다() = runBlocking {
        val id = custom()
        steps.insertAll(
            listOf(
                ExerciseStepEntity(exerciseId = id, stepNo = 3, description = "셋"),
                ExerciseStepEntity(exerciseId = id, stepNo = 1, photoPath = "exercise_photos/a/1_1.jpg.enc", description = "하나"),
            )
        )

        val loaded = steps.getSteps(id)

        assertEquals(listOf(1, 3), loaded.map { it.stepNo })
        assertEquals("exercise_photos/a/1_1.jpg.enc", loaded[0].photoPath)
        assertNull(loaded[1].photoPath)
    }

    @Test
    fun 고치면_단계를_통째로_바꾼다() = runBlocking {
        val id = custom()
        steps.insertAll(listOf(ExerciseStepEntity(exerciseId = id, stepNo = 1, description = "예전")))

        steps.replace(id, listOf(ExerciseStepEntity(exerciseId = id, stepNo = 2, description = "새로")))

        assertEquals(listOf("새로"), steps.getSteps(id).map { it.description })
    }

    @Test
    fun 다른_운동의_단계는_섞이지_않는다() = runBlocking {
        val a = custom()
        val b = exercises.insert(ExerciseEntity(ownerId = "user-a", name = "케이블", category = ExerciseCategory.CHEST))
        steps.insertAll(listOf(ExerciseStepEntity(exerciseId = a, stepNo = 1, description = "A")))
        steps.insertAll(listOf(ExerciseStepEntity(exerciseId = b, stepNo = 1, description = "B")))

        steps.replace(a, emptyList())

        assertTrue(steps.getSteps(a).isEmpty())
        assertEquals(listOf("B"), steps.getSteps(b).map { it.description })
    }

    @Test
    fun 주의할점과_영상링크를_저장하고_링크만_바꿀수있다() = runBlocking {
        val id = exercises.insert(
            ExerciseEntity(ownerId = "user-a", name = "레그프레스", category = ExerciseCategory.LEG, caution = "무릎 조심", videoUrl = "https://youtu.be/a")
        )

        exercises.setVideoUrl(id, "https://youtu.be/b")
        assertEquals("https://youtu.be/b", exercises.getById(id)!!.videoUrl)
        assertEquals("무릎 조심", exercises.getById(id)!!.caution)

        exercises.setVideoUrl(id, null)
        assertNull(exercises.getById(id)!!.videoUrl)
    }

    @Test
    fun 운동_고치기는_같은_행을_바꾼다() = runBlocking {
        val id = custom()
        val old = exercises.getById(id)!!

        exercises.update(old.copy(name = "레그 프레스 머신", caution = "천천히"))

        val updated = exercises.getById(id)!!
        assertEquals("레그 프레스 머신", updated.name)
        assertEquals("천천히", updated.caution)
        assertEquals(old.createdAt, updated.createdAt)
    }

    @Test
    fun 운동별_기록은_최근것부터() = runBlocking {
        val id = custom()
        fun record(started: Long, date: String, owner: String = "user-a") = WorkoutRecordEntity(
            ownerId = owner, exerciseId = id, exerciseName = "레그프레스", category = ExerciseCategory.LEG, date = date,
            startedAt = started, finishedAt = started + 1, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
        )
        db.workoutRecordDao().insert(record(100, "2026-12-01"))
        db.workoutRecordDao().insert(record(300, "2026-12-03"))
        db.workoutRecordDao().insert(record(200, "2026-12-02", owner = "someone-else"))

        val mine = db.workoutRecordDao().getByExercise("user-a", id)

        assertEquals(listOf("2026-12-03", "2026-12-01"), mine.map { it.date })
    }
}
