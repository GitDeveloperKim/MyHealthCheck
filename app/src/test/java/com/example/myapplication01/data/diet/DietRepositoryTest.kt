package com.example.myapplication01.data.diet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.data.photo.PhotoImages
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 식단 저장 규칙: 끼니 하나 · 안 먹음 · 빈 끼니 지우기 · 사진 · 어제와 같게 · 최근 음식 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DietRepositoryTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var dir: File
    private lateinit var photos: MealPhotoStore
    private lateinit var repo: DietRepository
    private val dao get() = db.mealDao()

    private val owner = "owner-a"
    private val today = "2026-12-03"
    private val yesterday = "2026-12-02"

    private val catalog get() = FoodCatalog.get(context)
    private fun food(name: String) = catalog.foods.single { it.name == name }

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        dir = File(context.cacheDir, "diet-repo-test").apply { deleteRecursively(); mkdirs() }
        photos = MealPhotoStore(dir, FakeCipher())
        repo = DietRepository(db, photos)
    }

    @After
    fun tearDown() {
        AppDispatchers.io = originalIo
        db.close()
        dir.deleteRecursively()
    }

    private fun day(date: String = today) = runBlocking { dao.getDay(owner, date) }.associateBy { it.meal.mealType }

    @Test
    fun 같은_끼니에_넣은_음식은_한_식사로_모인다() = runBlocking {
        repo.addFood(owner, today, MealType.LUNCH, food("김치찌개"), 1.0)
        repo.addFood(owner, today, MealType.LUNCH, food("쌀밥"), 1.5)
        repo.addItem(owner, today, MealType.DINNER, "  마라탕 ", 650)

        val meals = day()
        assertEquals(setOf(MealType.LUNCH, MealType.DINNER), meals.keys)
        val lunch = meals.getValue(MealType.LUNCH)
        assertEquals(listOf("김치찌개", "쌀밥"), lunch.sortedItems.map { it.name })
        assertEquals(230 + 473, lunch.kcal) // 315 × 1.5 = 472.5 → 473
        assertEquals("F001", lunch.sortedItems[1].foodCode)
        assertEquals(FoodSource.PRESET, lunch.sortedItems[1].source)
        val dinner = meals.getValue(MealType.DINNER).sortedItems.single()
        assertEquals("마라탕", dinner.name)
        assertNull(dinner.foodCode)
        assertEquals(FoodSource.MANUAL, dinner.source)
    }

    @Test
    fun 안먹음은_빈_끼니에만_되고_음식을_넣으면_풀린다() = runBlocking {
        assertTrue(repo.setSkipped(owner, today, MealType.BREAKFAST, true))
        assertTrue(day().getValue(MealType.BREAKFAST).meal.skipped)
        assertEquals(0, day().getValue(MealType.BREAKFAST).kcal)

        repo.addFood(owner, today, MealType.BREAKFAST, food("바나나"), 1.0)
        val breakfast = day().getValue(MealType.BREAKFAST)
        assertFalse(breakfast.meal.skipped)
        assertEquals(110, breakfast.kcal)

        // 음식이 있는 끼니는 안 먹음으로 못 바꿈
        assertFalse(repo.setSkipped(owner, today, MealType.BREAKFAST, true))
        assertFalse(day().getValue(MealType.BREAKFAST).meal.skipped)
    }

    @Test
    fun 안먹음을_취소하면_다시_입력안한_끼니가_된다() = runBlocking {
        repo.setSkipped(owner, today, MealType.LUNCH, true)
        repo.setSkipped(owner, today, MealType.LUNCH, false)

        assertTrue(day().isEmpty())
    }

    @Test
    fun 음식을_다_지우면_식사도_지워진다() = runBlocking {
        val id = repo.addFood(owner, today, MealType.LUNCH, food("라면"), 1.0)
        repo.deleteItem(id)

        assertTrue(day().isEmpty())
        repo.deleteItem(id) // 이미 지운 음식 — 아무 일 없음
    }

    @Test
    fun 인분을_고치면_kcal_도_바뀐다() = runBlocking {
        val id = repo.addFood(owner, today, MealType.LUNCH, food("라면"), 1.0)
        val item = dao.getItem(id)!!
        repo.updateItem(item.copy(servings = 0.5, kcal = food("라면").kcalFor(0.5)))

        val updated = dao.getItem(id)!!
        assertEquals(0.5, updated.servings, 0.0)
        assertEquals(250, updated.kcal)
    }

    private fun pickedImage(): Uri {
        val file = File(context.cacheDir, "meal-picked.jpg")
        file.writeBytes(PhotoImages.toJpeg(Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }))
        val uri = Uri.parse("content://media/picked/meal")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { java.io.FileInputStream(file) }
        return uri
    }

    @Test
    fun 사진만_넣어도_입력한_끼니이고_사진을_빼면_지워진다() = runBlocking {
        repo.setSkipped(owner, today, MealType.DINNER, true)
        assertTrue(repo.savePhoto(context.contentResolver, pickedImage(), owner, today, MealType.DINNER))

        val dinner = day().getValue(MealType.DINNER)
        assertFalse(dinner.meal.skipped) // 사진을 붙이면 먹은 것
        val path = dinner.meal.photoPath!!
        assertEquals(MealPhotoStore.relativePath(owner, today, dinner.meal.id), path)
        assertNotNull(photos.load(path))
        assertTrue(dinner.items.isEmpty())

        repo.removePhoto(owner, today, MealType.DINNER)
        assertTrue(day().isEmpty())
        assertFalse(File(dir, path).exists())
    }

    @Test
    fun 사진을_읽지_못하면_빈_식사를_남기지_않는다() = runBlocking {
        val broken = Uri.parse("content://media/picked/broken")
        shadowOf(context.contentResolver).registerInputStreamSupplier(broken) { "not an image".byteInputStream() }

        assertFalse(repo.savePhoto(context.contentResolver, broken, owner, today, MealType.LUNCH))
        assertTrue(day().isEmpty())
    }

    @Test
    fun 음식이_있는_끼니에서_사진을_빼도_음식은_남는다() = runBlocking {
        repo.addFood(owner, today, MealType.LUNCH, food("비빔밥"), 1.0)
        repo.savePhoto(context.contentResolver, pickedImage(), owner, today, MealType.LUNCH)
        repo.removePhoto(owner, today, MealType.LUNCH)

        val lunch = day().getValue(MealType.LUNCH)
        assertNull(lunch.meal.photoPath)
        assertEquals(listOf("비빔밥"), lunch.items.map { it.name })
    }

    @Test
    fun 어제_같은_끼니를_그대로_넣는다() = runBlocking {
        repo.addFood(owner, yesterday, MealType.LUNCH, food("짜장면"), 1.0)
        repo.addFood(owner, yesterday, MealType.LUNCH, food("탕수육"), 0.5)
        repo.addFood(owner, yesterday, MealType.DINNER, food("라면"), 1.0)

        assertEquals(2, repo.copyMeal(owner, yesterday, today, MealType.LUNCH))
        assertEquals(0, repo.copyMeal(owner, yesterday, today, MealType.BREAKFAST)) // 어제 아침 기록 없음

        val lunch = day().getValue(MealType.LUNCH)
        assertEquals(listOf("짜장면", "탕수육"), lunch.sortedItems.map { it.name })
        assertEquals(800 + 250, lunch.kcal)
        assertEquals(2, day(yesterday).getValue(MealType.LUNCH).items.size) // 어제 기록은 그대로
        assertFalse(day().containsKey(MealType.BREAKFAST))
    }

    @Test
    fun 최근_먹은_음식은_이름별로_하나씩_최근_것부터() = runBlocking {
        repo.addFood(owner, yesterday, MealType.LUNCH, food("라면"), 1.0)
        repo.addFood(owner, yesterday, MealType.DINNER, food("김밥"), 1.0)
        repo.addFood(owner, today, MealType.LUNCH, food("라면"), 2.0)
        repo.addItem("owner-b", today, MealType.LUNCH, "다른 사람 음식", 100)

        val recent = repo.recentItems(owner)
        assertEquals(listOf("라면", "김밥"), recent.map { it.name })
        assertEquals(2.0, recent[0].servings, 0.0) // 가장 최근에 먹은 양
    }

    @Test
    fun 계정과_날짜별로_따로_저장된다() = runBlocking {
        repo.addFood(owner, today, MealType.LUNCH, food("라면"), 1.0)
        repo.addFood("owner-b", today, MealType.LUNCH, food("김밥"), 1.0)
        repo.addFood(owner, yesterday, MealType.LUNCH, food("우동"), 1.0)

        assertEquals(listOf("라면"), day().getValue(MealType.LUNCH).items.map { it.name })
        assertEquals(listOf("우동"), day(yesterday).getValue(MealType.LUNCH).items.map { it.name })
    }

    @Test
    fun 시간에_맞는_끼니() {
        assertEquals(MealType.SNACK, MealType.forHour(3))
        assertEquals(MealType.BREAKFAST, MealType.forHour(7))
        assertEquals(MealType.LUNCH, MealType.forHour(12))
        assertEquals(MealType.SNACK, MealType.forHour(16))
        assertEquals(MealType.DINNER, MealType.forHour(19))
        assertEquals(MealType.SNACK, MealType.forHour(23))
        assertEquals(1.0, MealType.values().sumOf { it.shareOfDay }, 1e-9) // 30 + 35 + 35 + 간식 0
    }
}
