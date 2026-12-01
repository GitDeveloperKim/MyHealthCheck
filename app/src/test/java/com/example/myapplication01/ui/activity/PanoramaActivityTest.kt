package com.example.myapplication01.ui.activity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.SeekBar
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.time.Duration

/** 파노라마 보기: 오운완 사진을 날짜 순서대로, 사용자가 고른 간격(1~3초)으로 넘긴다 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PanoramaActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private var controller: ActivityController<PanoramaActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        PhotoStore.setInstanceForTesting(PhotoStore(context.filesDir, FakeCipher(), db.dailyPhotoDao()))
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        AppDispatchers.io = originalIo
        PhotoStore.setInstanceForTesting(null)
        AppDatabase.setInstanceForTesting(null)
        db.close()
        File(context.filesDir, PhotoStore.PHOTO_DIR).deleteRecursively()
    }

    private fun savePhotos(vararg dates: String) = runBlocking {
        dates.forEach {
            PhotoStore.get(context).save(Bitmap.createBitmap(20, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }, owner, it)
        }
    }

    private fun launch() {
        controller = Robolectric.buildActivity(PanoramaActivity::class.java, PanoramaActivity.newIntent(context)).setup()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun caption() = view<TextView>(R.id.dateCaption).text.toString()
    private fun counter() = view<TextView>(R.id.counter).text.toString()

    @Test
    fun 가장_오래된_사진부터_보여준다() {
        savePhotos("2026-12-03", "2026-11-20", "2026-12-01")

        launch()

        assertEquals("2026.11.20 오운완", caption())
        assertEquals("1 / 3", counter())
    }

    @Test
    fun 기본_2초마다_다음_날짜_사진으로_넘어가고_끝나면_처음으로() {
        savePhotos("2026-11-20", "2026-12-01", "2026-12-03")
        launch()

        advance(2_050)
        assertEquals("2026.12.01 오운완", caption())
        assertEquals("2 / 3", counter())

        advance(2_000)
        assertEquals("2026.12.03 오운완", caption())

        advance(2_000)
        assertEquals("2026.11.20 오운완", caption())
        assertEquals("1 / 3", counter())
    }

    @Test
    fun 간격_기본값은_2초() {
        savePhotos("2026-12-01")
        launch()

        assertEquals("간격 2.0초", view<TextView>(R.id.intervalLabel).text.toString())
        assertEquals(2_000L, activity.intervalMs)
    }

    @Test
    fun 간격을_1초로_바꾸면_1초마다_넘어간다() {
        savePhotos("2026-11-20", "2026-12-01", "2026-12-03")
        launch()

        view<SeekBar>(R.id.intervalSeek).progress = 0
        assertEquals("간격 1.0초", view<TextView>(R.id.intervalLabel).text.toString())
        advance(2_050) // 이미 걸려 있던 2초 대기가 끝나고 다음 사진
        assertEquals("2026.12.01 오운완", caption())

        advance(1_000)
        assertEquals("2026.12.03 오운완", caption())
    }

    @Test
    fun 간격은_1초부터_3초까지_0_5초_단위() {
        assertEquals(1_000L, PanoramaActivity.intervalFromProgress(0))
        assertEquals(1_500L, PanoramaActivity.intervalFromProgress(1))
        assertEquals(3_000L, PanoramaActivity.intervalFromProgress(4))
        assertEquals(3_000L, PanoramaActivity.intervalFromProgress(99))
        assertEquals(2, PanoramaActivity.progressFromInterval(2_000L))
        assertEquals(4, PanoramaActivity.progressFromInterval(10_000L))
    }

    @Test
    fun 고른_간격은_다음에_열때도_유지된다() {
        savePhotos("2026-12-01")
        launch()
        view<SeekBar>(R.id.intervalSeek).progress = 4
        controller!!.pause().stop().destroy()

        controller = Robolectric.buildActivity(PanoramaActivity::class.java, PanoramaActivity.newIntent(context)).setup()
        idle()

        assertEquals(3_000L, activity.intervalMs)
        assertEquals("간격 3.0초", view<TextView>(R.id.intervalLabel).text.toString())
    }

    @Test
    fun 사진이_없으면_안내문구() {
        launch()

        assertEquals(View.VISIBLE, view<View>(R.id.emptyText).visibility)
        assertEquals(View.GONE, view<View>(R.id.dateCaption).visibility)
    }

    @Test
    fun 닫기를_누르면_달력으로_돌아간다() {
        savePhotos("2026-12-01")
        launch()

        view<View>(R.id.closeButton).performClick()

        assertTrue(activity.isFinishing)
    }
}
