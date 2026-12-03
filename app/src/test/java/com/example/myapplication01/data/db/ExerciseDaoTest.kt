package com.example.myapplication01.data.db

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * exercise 테이블: 기본 운동 채우기, 사용자별 운동 목록, 삭제(숨김).
 * SQLCipher 는 JVM 테스트에서 쓸 수 없어 암호화 없는 메모리 DB 로 같은 스키마/콜백을 검증한다.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExerciseDaoTest {

    private lateinit var db: AppDatabase
    private lateinit var dao: ExerciseDao

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(ApplicationProvider.getApplicationContext())
        dao = db.exerciseDao()
    }

    @After
    fun tearDown() = db.close()

    private fun visible(ownerId: String?) = runBlocking { dao.observeVisible(ownerId).first() }

    @Test
    fun DB가_처음_만들어지면_기본운동이_들어간다() {
        val names = visible(null).map { it.name }

        assertEquals(listOf("벤치프레스", "스쿼트", "데드리프트", "렛풀다운", "아령들기", "크런치", "플랭크", "걷기", "달리기", "실내 자전거", "줄넘기"), names)
        assertEquals(DefaultExercises.all.size, runBlocking { dao.countDefaults() })
    }

    @Test
    fun 기본운동은_부위와_그림이름을_가진다() {
        val byName = visible(null).associateBy { it.name }

        assertEquals(ExerciseCategory.CHEST, byName.getValue("벤치프레스").category)
        assertEquals(ExerciseCategory.LEG, byName.getValue("스쿼트").category)
        assertEquals(ExerciseCategory.BACK, byName.getValue("데드리프트").category)
        assertEquals(ExerciseCategory.BACK, byName.getValue("렛풀다운").category)
        assertEquals(ExerciseCategory.ARM, byName.getValue("아령들기").category)
        assertEquals(ExerciseCategory.ABS, byName.getValue("크런치").category)
        assertEquals(ExerciseCategory.ABS, byName.getValue("플랭크").category)
        assertEquals("ic_muscle_chest_64", byName.getValue("벤치프레스").imageResName)
        byName.values.forEach {
            assertNull(it.ownerId)
            assertTrue(!it.isDeleted)
        }
    }

    @Test
    fun 모든_부위에_기본운동이_하나_이상_있다() {
        val categories = visible(null).map { it.category }.toSet()

        assertEquals(ExerciseCategory.values().toSet(), categories)
    }

    @Test
    fun 사용자가_추가한_운동은_그_사용자에게만_보인다() = runBlocking {
        dao.insert(ExerciseEntity(ownerId = "user-a", name = "사이드 플랭크", category = ExerciseCategory.ABS))
        dao.insert(ExerciseEntity(ownerId = "user-b", name = "레그프레스", category = ExerciseCategory.LEG))

        val forA = visible("user-a").map { it.name }
        val forB = visible("user-b").map { it.name }
        val loggedOut = visible(null).map { it.name }

        assertTrue("사이드 플랭크" in forA)
        assertTrue("레그프레스" !in forA)
        assertTrue("레그프레스" in forB)
        assertTrue("사이드 플랭크" !in forB)
        assertEquals(DefaultExercises.all.size, loggedOut.size)
    }

    @Test
    fun 추가한_운동은_기본운동_뒤에_등록순으로_나온다() = runBlocking {
        dao.insert(ExerciseEntity(ownerId = "user-a", name = "레그레이즈", category = ExerciseCategory.ABS))
        dao.insert(ExerciseEntity(ownerId = "user-a", name = "사이드 플랭크", category = ExerciseCategory.ABS))

        val names = visible("user-a").map { it.name }

        assertEquals(listOf("레그레이즈", "사이드 플랭크"), names.takeLast(2))
    }

    @Test
    fun 삭제한_운동은_목록에서_숨겨지지만_행은_남는다() = runBlocking {
        val id = dao.insert(ExerciseEntity(ownerId = "user-a", name = "레그레이즈", category = ExerciseCategory.ABS))

        dao.markDeleted(id)

        assertTrue(visible("user-a").none { it.id == id })
        assertTrue(dao.getById(id)!!.isDeleted)
    }

    @Test
    fun 기본운동도_삭제하면_숨겨진다() = runBlocking {
        val squat = visible(null).first { it.name == "스쿼트" }

        dao.markDeleted(squat.id)

        assertTrue(visible(null).none { it.name == "스쿼트" })
    }
}
