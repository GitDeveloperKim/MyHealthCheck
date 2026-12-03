package com.example.myapplication01.data.photo

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 식사 사진: 경로 · 암호화 저장 · 지우기 범위 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MealPhotoStoreTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var dir: File
    private lateinit var store: MealPhotoStore

    @Before
    fun setUp() {
        dir = File(context.cacheDir, "meal-photo-test").apply { deleteRecursively(); mkdirs() }
        store = MealPhotoStore(dir, FakeCipher())
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    @Test
    fun 경로는_날짜와_식사id로_정해진다() {
        assertEquals("meal_photos/owner1/2026-12-03_7.jpg.enc", MealPhotoStore.relativePath("owner1", "2026-12-03", 7))
        assertThrows(IllegalArgumentException::class.java) { MealPhotoStore.relativePath("a/b", "2026-12-03", 1) }
        assertThrows(IllegalArgumentException::class.java) { MealPhotoStore.relativePath("owner1", "12/03", 1) }
        assertThrows(IllegalArgumentException::class.java) { MealPhotoStore.relativePath("owner1", "2026-12-03", 0) }
    }

    @Test
    fun 암호화해서_저장하고_다시_읽는다() {
        val path = store.save(Bitmap.createBitmap(50, 20, Bitmap.Config.ARGB_8888), "owner1", "2026-12-03", 3)

        val file = File(dir, path)
        val bytes = file.readBytes()
        assertFalse(bytes[0] == 0xFF.toByte() && bytes[1] == 0xD8.toByte()) // 평문 JPEG 가 아님
        assertEquals(50, store.load(path)!!.width)
    }

    @Test
    fun 이_폴더_밖의_파일은_지우지_않는다() {
        val outside = File(dir, "workout_photos/owner1/2026-12-03.jpg.enc").apply { parentFile!!.mkdirs(); writeText("x") }
        store.delete("workout_photos/owner1/2026-12-03.jpg.enc")
        store.delete("meal_photos/../workout_photos/owner1/2026-12-03.jpg.enc")
        assertNotNull(outside.takeIf { it.exists() })

        val path = store.save(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), "owner1", "2026-12-03", 1)
        store.delete(path)
        assertFalse(File(dir, path).exists())
        assertNull(store.load(path))
    }
}
