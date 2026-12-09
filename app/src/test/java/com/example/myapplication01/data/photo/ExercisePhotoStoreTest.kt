package com.example.myapplication01.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** 내 운동 방법 사진: 암호화 저장 · 읽기 · 지우기 · 경로 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExercisePhotoStoreTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var dir: File
    private lateinit var store: ExercisePhotoStore

    @Before
    fun setUp() {
        dir = File(context.cacheDir, "exercise-photo-test").apply { deleteRecursively(); mkdirs() }
        store = ExercisePhotoStore(dir, FakeCipher())
    }

    @After
    fun tearDown() {
        dir.deleteRecursively()
    }

    private fun bitmap() = Bitmap.createBitmap(40, 30, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    @Test
    fun 경로는_계정_운동_단계별() {
        assertEquals("exercise_photos/owner1/7_2.jpg.enc", ExercisePhotoStore.relativePath("owner1", 7, 2))
        assertThrows(IllegalArgumentException::class.java) { ExercisePhotoStore.relativePath("../x", 7, 1) }
        assertThrows(IllegalArgumentException::class.java) { ExercisePhotoStore.relativePath("owner1", 7, 4) }
        assertThrows(IllegalArgumentException::class.java) { ExercisePhotoStore.relativePath("owner1", 0, 1) }
    }

    @Test
    fun 저장하면_암호화된_파일이_생기고_다시_읽을수있다() {
        val path = store.save(bitmap(), "owner1", 7, 1)

        val file = File(dir, path)
        assertTrue(file.exists())
        // 파일 앞부분이 JPEG 표시(FF D8)가 아니다 = 암호화됨
        assertFalse(file.readBytes().take(2) == listOf(0xFF.toByte(), 0xD8.toByte()))
        val loaded = store.load(path)
        assertNotNull(loaded)
        assertEquals(40, loaded!!.width)
    }

    @Test
    fun 같은_단계에_다시_저장하면_교체() {
        val first = store.save(bitmap(), "owner1", 7, 1)
        val second = store.save(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888), "owner1", 7, 1)

        assertEquals(first, second)
        assertEquals(20, store.load(second)!!.width)
        assertEquals(1, File(dir, "exercise_photos/owner1").listFiles()!!.size) // 임시 파일이 남지 않음
    }

    @Test
    fun 지우면_파일이_사라지고_다른_폴더는_건드리지_않는다() {
        val path = store.save(bitmap(), "owner1", 7, 1)
        val other = File(dir, "workout_photos/keep.txt").apply { parentFile!!.mkdirs(); writeText("x") }

        store.delete(path)
        store.delete("workout_photos/keep.txt") // 이 저장소 폴더가 아니면 무시

        assertFalse(File(dir, path).exists())
        assertTrue(other.exists())
        assertNull(store.load(path))
    }

    @Test
    fun 다른_키로는_열수없다() {
        val path = store.save(bitmap(), "owner1", 7, 1)

        assertNull(ExercisePhotoStore(dir, FakeCipher()).load(path))
    }
}
