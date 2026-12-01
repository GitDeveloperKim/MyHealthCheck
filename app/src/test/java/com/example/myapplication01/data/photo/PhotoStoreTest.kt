package com.example.myapplication01.data.photo

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.io.FileInputStream
import org.robolectric.Shadows.shadowOf

/** 오늘의 오운완 사진 저장: 경로, 암호화, 하루 1장 교체, 읽기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoStoreTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var filesDir: File
    private lateinit var store: PhotoStore
    private var clock = 1_000L

    private val owner = "a".repeat(64)
    private val date = "2026-12-01"

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        filesDir = File(context.filesDir, "photo-store-test").apply { deleteRecursively(); mkdirs() }
        store = PhotoStore(filesDir, FakeCipher(), db.dailyPhotoDao(), now = { clock })
    }

    @After
    fun tearDown() {
        db.close()
        filesDir.deleteRecursively()
    }

    /** 갤러리에서 고른 사진처럼 content Uri 로 읽을 수 있게 등록 (Robolectric 은 등록한 Uri 만 열 수 있다) */
    private fun galleryUri(file: File): Uri {
        val uri = Uri.parse("content://media/picked/${file.name}")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { FileInputStream(file) }
        return uri
    }

    private fun bitmap(w: Int, h: Int, color: Int = Color.RED) =
        Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(color) }

    @Test
    fun 경로는_workout_photos_아래_계정_날짜별_암호화파일() {
        assertEquals("workout_photos/$owner/2026-12-01.jpg.enc", PhotoStore.relativePath(owner, date))
    }

    @Test(expected = IllegalArgumentException::class)
    fun 경로에_쓸수없는_계정id는_거부한다() {
        PhotoStore.relativePath("../other", date)
    }

    @Test(expected = IllegalArgumentException::class)
    fun 날짜형식이_아니면_거부한다() {
        PhotoStore.relativePath(owner, "2026/12/01")
    }

    @Test
    fun 저장하면_암호화된_파일과_DB_행이_생긴다() = runBlocking {
        store.save(bitmap(300, 200), owner, date)

        val file = File(filesDir, "workout_photos/$owner/2026-12-01.jpg.enc")
        assertTrue(file.exists())
        // 평문 JPEG(FF D8 로 시작)가 아니어야 한다
        val head = file.readBytes().take(2)
        assertNotEquals(listOf(0xFF.toByte(), 0xD8.toByte()), head)
        assertFalse(File(file.parentFile, "${file.name}.tmp").exists())

        val row = db.dailyPhotoDao().get(owner, date)!!
        assertEquals("workout_photos/$owner/2026-12-01.jpg.enc", row.photoPath)
        assertEquals(1_000L, row.updatedAt)
    }

    @Test
    fun 저장한_사진을_다시_읽을수_있다() = runBlocking {
        store.save(bitmap(300, 200), owner, date)

        val loaded = store.load(owner, date)

        assertNotNull(loaded)
        assertEquals(300, loaded!!.width)
        assertEquals(200, loaded.height)
    }

    @Test
    fun 같은날_다시_저장하면_교체된다_하루1장() = runBlocking {
        store.save(bitmap(300, 200), owner, date)
        clock = 2_000L

        store.save(bitmap(120, 240), owner, date)

        assertEquals(1, File(filesDir, "workout_photos/$owner").listFiles()!!.size)
        assertEquals(2_000L, db.dailyPhotoDao().get(owner, date)!!.updatedAt)
        assertEquals(120, store.load(owner, date)!!.width)
    }

    @Test
    fun 날짜와_계정이_다르면_따로_저장된다() = runBlocking {
        store.save(bitmap(10, 10), owner, date)
        store.save(bitmap(20, 20), owner, "2026-12-02")
        store.save(bitmap(30, 30), "b".repeat(64), date)

        assertEquals(10, store.load(owner, date)!!.width)
        assertEquals(20, store.load(owner, "2026-12-02")!!.width)
        assertEquals(30, store.load("b".repeat(64), date)!!.width)
    }

    @Test
    fun 사진이_없으면_null() = runBlocking {
        assertNull(store.load(owner, date))
    }

    @Test
    fun 키가_바뀌어_복호화할수_없으면_null() = runBlocking {
        store.save(bitmap(10, 10), owner, date)
        val otherKeyStore = PhotoStore(filesDir, FakeCipher(), db.dailyPhotoDao())

        assertNull(otherKeyStore.load(owner, date))
    }

    @Test
    fun 파일이_지워졌으면_null() = runBlocking {
        store.save(bitmap(10, 10), owner, date)
        File(filesDir, PhotoStore.relativePath(owner, date)).delete()

        assertNull(store.load(owner, date))
    }

    @Test
    fun 갤러리_사진을_줄여서_저장한다() = runBlocking {
        val source = File(context.cacheDir, "picked.jpg")
        source.writeBytes(PhotoImages.toJpeg(bitmap(2160, 1440)))

        val saved = store.saveFromUri(context.contentResolver, galleryUri(source), owner, date)

        assertTrue(saved)
        val loaded = store.load(owner, date)!!
        assertEquals(1080, loaded.width)
        assertEquals(720, loaded.height)
    }

    @Test
    fun 사진이_아닌_파일이면_저장하지_않는다() = runBlocking {
        val source = File(context.cacheDir, "not-image.jpg").apply { writeText("hello") }

        val saved = store.saveFromUri(context.contentResolver, galleryUri(source), owner, date)

        assertFalse(saved)
        assertNull(db.dailyPhotoDao().get(owner, date))
    }
}
