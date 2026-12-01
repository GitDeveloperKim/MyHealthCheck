package com.example.myapplication01.data.db

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** workout_record: 날짜별 기록을 운동한 시간 순서대로 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WorkoutRecordDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: WorkoutRecordDao

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        dao = db.workoutRecordDao()
    }

    @After
    fun tearDown() = db.close()

    private fun record(
        name: String,
        startedAt: Long,
        ownerId: String = "user-a",
        date: String = "2026-12-01",
        category: ExerciseCategory = ExerciseCategory.CHEST,
    ) = WorkoutRecordEntity(
        ownerId = ownerId,
        exerciseId = null,
        exerciseName = name,
        category = category,
        date = date,
        startedAt = startedAt,
        finishedAt = startedAt + 600_000,
        sets = 3,
        reps = 10,
        exerciseMs = 360_000,
        restMs = 120_000,
    )

    @Test
    fun 저장한_기록의_모든값이_그대로_읽힌다() = runBlocking {
        val saved = record("벤치프레스", startedAt = 1_000L).copy(exerciseId = 1)
        val id = dao.insert(saved)

        val loaded = dao.getByDate("user-a", "2026-12-01").single()

        assertEquals(saved.copy(id = id), loaded)
    }

    @Test
    fun 그날_기록은_운동한_시간_순서대로_나온다() = runBlocking {
        // 저장 순서와 상관없이 시작 시각 순
        dao.insert(record("스쿼트", startedAt = 3_000L))
        dao.insert(record("벤치프레스", startedAt = 1_000L))
        dao.insert(record("데드리프트", startedAt = 2_000L))

        val names = dao.observeByDate("user-a", "2026-12-01").first().map { it.exerciseName }

        assertEquals(listOf("벤치프레스", "데드리프트", "스쿼트"), names)
    }

    @Test
    fun 다른날짜와_다른사용자의_기록은_나오지_않는다() = runBlocking {
        dao.insert(record("벤치프레스", startedAt = 1_000L))
        dao.insert(record("어제운동", startedAt = 500L, date = "2026-11-30"))
        dao.insert(record("남의운동", startedAt = 1_500L, ownerId = "user-b"))

        val names = dao.getByDate("user-a", "2026-12-01").map { it.exerciseName }

        assertEquals(listOf("벤치프레스"), names)
    }

    @Test
    fun 운동목록의_운동과_연결해서_저장할수_있다() = runBlocking {
        val bench = db.exerciseDao().observeVisible(null).first().first { it.name == "벤치프레스" }

        dao.insert(record("벤치프레스", startedAt = 1_000L).copy(exerciseId = bench.id))

        assertEquals(bench.id, dao.getByDate("user-a", "2026-12-01").single().exerciseId)
    }

    @Test
    fun 기간안에_운동한_날짜를_중복없이_날짜순으로() = runBlocking {
        dao.insert(record("벤치프레스", startedAt = 1L, date = "2026-12-10"))
        dao.insert(record("스쿼트", startedAt = 2L, date = "2026-12-10"))
        dao.insert(record("데드리프트", startedAt = 3L, date = "2026-12-03"))
        dao.insert(record("지난달", startedAt = 4L, date = "2026-11-30"))
        dao.insert(record("다음달", startedAt = 5L, date = "2027-01-01"))
        dao.insert(record("남의운동", startedAt = 6L, date = "2026-12-05", ownerId = "user-b"))

        val dates = dao.observeDatesBetween("user-a", "2026-12-01", "2026-12-31").first()

        assertEquals(listOf("2026-12-03", "2026-12-10"), dates)
    }

    // ---------- daily_photo ----------

    @Test
    fun 사진은_날짜순으로_전부_가져온다() = runBlocking {
        val photos = db.dailyPhotoDao()
        photos.upsert(DailyPhotoEntity("user-a", "2026-12-03", "p3", 1))
        photos.upsert(DailyPhotoEntity("user-a", "2026-11-20", "p1", 1))
        photos.upsert(DailyPhotoEntity("user-a", "2026-12-01", "p2", 1))
        photos.upsert(DailyPhotoEntity("user-b", "2026-12-02", "x", 1))

        assertEquals(listOf("2026-11-20", "2026-12-01", "2026-12-03"), photos.getAll("user-a").map { it.date })
        assertEquals(3, photos.count("user-a"))
        assertEquals(0, photos.count("nobody"))
    }

    @Test
    fun 날짜_부위별로_세트수를_합친다() = runBlocking {
        dao.insert(record("벤치프레스", startedAt = 1L, date = "2026-12-15").copy(sets = 3))
        dao.insert(record("벤치프레스", startedAt = 2L, date = "2026-12-15").copy(sets = 2))
        dao.insert(record("스쿼트", startedAt = 3L, date = "2026-12-15", category = ExerciseCategory.LEG).copy(sets = 4))
        dao.insert(record("벤치프레스", startedAt = 4L, date = "2026-12-14").copy(sets = 1))
        dao.insert(record("기간밖", startedAt = 5L, date = "2026-12-01").copy(sets = 9))
        dao.insert(record("남의운동", startedAt = 6L, date = "2026-12-15", ownerId = "user-b").copy(sets = 9))

        val rows = dao.observeCategorySets("user-a", "2026-12-09", "2026-12-15").first()

        assertEquals(
            setOf(
                CategorySetsRow("2026-12-14", ExerciseCategory.CHEST, 1),
                CategorySetsRow("2026-12-15", ExerciseCategory.CHEST, 5),
                CategorySetsRow("2026-12-15", ExerciseCategory.LEG, 4),
            ),
            rows.toSet(),
        )
    }

    @Test
    fun 부하계산용_기간이후_부위별_운동한날() = runBlocking {
        dao.insert(record("벤치프레스", startedAt = 1L, date = "2026-12-14"))
        dao.insert(record("벤치프레스", startedAt = 2L, date = "2026-12-14")) // 같은 날 · 같은 부위는 한 번
        dao.insert(record("스쿼트", startedAt = 3L, date = "2026-12-13", category = ExerciseCategory.LEG))
        dao.insert(record("오래전", startedAt = 4L, date = "2026-11-01"))
        dao.insert(record("남의운동", startedAt = 5L, date = "2026-12-14", ownerId = "user-b", category = ExerciseCategory.ARM))

        val rows = dao.observeTrainedDaysSince("user-a", "2026-12-01").first()

        assertEquals(
            setOf(CategoryDateRow("2026-12-14", ExerciseCategory.CHEST), CategoryDateRow("2026-12-13", ExerciseCategory.LEG)),
            rows.toSet(),
        )
        assertEquals(2, rows.size)
    }

    @Test
    fun 부위별_마지막으로_운동한날() = runBlocking {
        dao.insert(record("벤치프레스", startedAt = 1L, date = "2026-11-01"))
        dao.insert(record("벤치프레스", startedAt = 2L, date = "2026-12-10"))
        dao.insert(record("스쿼트", startedAt = 3L, date = "2026-12-03", category = ExerciseCategory.LEG))
        dao.insert(record("남의운동", startedAt = 4L, date = "2026-12-14", ownerId = "user-b"))

        val rows = dao.observeLastTrained("user-a").first()

        assertEquals(
            setOf(CategoryLastDateRow(ExerciseCategory.CHEST, "2026-12-10"), CategoryLastDateRow(ExerciseCategory.LEG, "2026-12-03")),
            rows.toSet(),
        )
    }
}
