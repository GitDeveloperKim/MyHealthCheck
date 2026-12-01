package com.example.myapplication01.ui.fragment

import android.content.Context
import android.graphics.Bitmap
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.activity.PanoramaActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.tabs.TabLayout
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
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.Calendar

/** 프로필의 Calendar 탭: 운동한 날 표시, 달 이동, 날짜 눌러 기록 보기, 파노라마 보기 버튼 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class CalendarFragmentTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    /** 오늘 = 2026-12-15 (화) 12:00, 기기 시간대 */
    private val fixedNow = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        PhotoStore.setInstanceForTesting(PhotoStore(context.filesDir, FakeCipher(), db.dailyPhotoDao()))
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { fixedNow }
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        PreferenceManager.saveProfile(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE)
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        PhotoStore.setInstanceForTesting(null)
        AppDatabase.setInstanceForTesting(null)
        db.close()
        File(context.filesDir, PhotoStore.PHOTO_DIR).deleteRecursively()
    }

    // ---------- 도우미 ----------

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private fun selectTab(position: Int) {
        view<TabLayout>(R.id.tabs).getTabAt(position)!!.select()
        idle()
    }

    private fun openCalendar() = selectTab(2)

    private fun record(date: String, name: String = "벤치프레스") = WorkoutRecordEntity(
        ownerId = owner, exerciseId = null, exerciseName = name, category = ExerciseCategory.CHEST, date = date,
        startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
    )

    private fun insert(vararg dates: String) = runBlocking { dates.forEach { db.workoutRecordDao().insert(record(it)) } }

    /** 달력 칸 (contentDescription 에 yyyy-MM-dd 가 들어 있다) */
    private fun dayCell(date: String): View? {
        val grid = view<RecyclerView>(R.id.dayGrid)
        grid.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(3000, View.MeasureSpec.AT_MOST))
        grid.layout(0, 0, 1080, grid.measuredHeight)
        return (0 until grid.childCount).map { grid.getChildAt(it) }.firstOrNull { it.contentDescription == date }
    }

    private fun hasDot(date: String) = dayCell(date)!!.findViewById<View>(R.id.dayDot).visibility == View.VISIBLE

    private fun currentFragment() = activity.supportFragmentManager.findFragmentById(R.id.fragment_view)

    // ---------- 탭 ----------

    @Test
    fun 캘린더탭을_누르면_이번달_달력이_보인다() {
        openCalendar()

        assertEquals(View.GONE, view<View>(R.id.profileContent).visibility)
        assertEquals(View.VISIBLE, view<View>(R.id.calendarContainer).visibility)
        assertEquals("2026년 12월", view<TextView>(R.id.monthTitle).text.toString())
        assertNotNull(dayCell("2026-12-01"))
        assertNotNull(dayCell("2026-12-31"))
    }

    @Test
    fun 그래프탭은_그래프화면() {
        selectTab(1)

        assertEquals(View.VISIBLE, view<View>(R.id.graphContent).visibility)
        assertEquals(View.GONE, view<View>(R.id.profileContent).visibility)
        assertEquals(View.GONE, view<View>(R.id.calendarContainer).visibility)
        assertNotNull(view<View>(R.id.chart))
    }

    @Test
    fun 프로필탭으로_돌아오면_프로필이_보인다() {
        openCalendar()

        selectTab(0)

        assertEquals(View.VISIBLE, view<View>(R.id.profileContent).visibility)
        assertEquals(View.GONE, view<View>(R.id.calendarContainer).visibility)
    }

    // ---------- 운동한 날 표시 ----------

    @Test
    fun 운동기록이_있는_날에_점이_찍히고_이번달_운동일수가_보인다() {
        insert("2026-12-03", "2026-12-10", "2026-12-10", "2026-11-28")

        openCalendar()

        assertTrue(hasDot("2026-12-03"))
        assertTrue(hasDot("2026-12-10"))
        assertFalse(hasDot("2026-12-04"))
        assertEquals("이번 달 운동 2일", view<TextView>(R.id.monthSummary).text.toString())
    }

    @Test
    fun 운동을_완료하면_달력에_바로_반영된다() {
        openCalendar()
        assertFalse(hasDot("2026-12-15"))

        insert("2026-12-15")
        idle()

        assertTrue(hasDot("2026-12-15"))
        assertEquals("이번 달 운동 1일", view<TextView>(R.id.monthSummary).text.toString())
    }

    @Test
    fun 오늘은_둥근_테두리로_표시된다() {
        openCalendar()

        assertNotNull(dayCell("2026-12-15")!!.findViewById<TextView>(R.id.dayNumber).background)
        assertNull(dayCell("2026-12-14")!!.findViewById<TextView>(R.id.dayNumber).background)
    }

    // ---------- 달 이동 ----------

    @Test
    fun 이전달로_가면_그달의_운동한_날이_보인다() {
        insert("2026-11-28")
        openCalendar()

        view<Button>(R.id.prevMonthButton).performClick()
        idle()

        assertEquals("2026년 11월", view<TextView>(R.id.monthTitle).text.toString())
        assertTrue(hasDot("2026-11-28"))
        assertEquals("이번 달 운동 1일", view<TextView>(R.id.monthSummary).text.toString())
        assertTrue(view<Button>(R.id.nextMonthButton).isEnabled)
    }

    @Test
    fun 이번달보다_뒤로는_갈수없다() {
        openCalendar()

        assertFalse(view<Button>(R.id.nextMonthButton).isEnabled)
        view<Button>(R.id.prevMonthButton).performClick()
        view<Button>(R.id.nextMonthButton).performClick()
        idle()

        assertEquals("2026년 12월", view<TextView>(R.id.monthTitle).text.toString())
        assertFalse(view<Button>(R.id.nextMonthButton).isEnabled)
    }

    @Test
    fun 해를_넘겨_이동한다() {
        openCalendar()

        repeat(12) { view<Button>(R.id.prevMonthButton).performClick() }
        idle()

        assertEquals("2025년 12월", view<TextView>(R.id.monthTitle).text.toString())
    }

    // ---------- 날짜 누르기 ----------

    @Test
    fun 지난날짜를_누르면_그날_기록을_보기전용으로_연다() {
        insert("2026-12-03")
        openCalendar()

        dayCell("2026-12-03")!!.performClick()
        idle()

        val fragment = currentFragment()
        assertTrue(fragment is RecordFragment)
        assertEquals("2026.12.03 오운완", view<TextView>(R.id.recordTitle).text.toString())
        assertFalse(view<View>(R.id.photoCard).isClickable)
    }

    @Test
    fun 보기전용에서_뒤로가면_달력으로_돌아온다() {
        openCalendar()
        view<Button>(R.id.prevMonthButton).performClick()
        idle()
        dayCell("2026-11-03")!!.performClick()
        idle()

        activity.onBackPressedDispatcher.onBackPressed()
        idle()

        assertTrue(currentFragment() is MainFragment)
        assertEquals(View.VISIBLE, view<View>(R.id.calendarContainer).visibility)
        assertEquals("2026년 11월", view<TextView>(R.id.monthTitle).text.toString())
    }

    @Test
    fun 오늘을_누르면_사진을_넣을수있는_오늘_기록화면이_열린다() {
        openCalendar()

        dayCell("2026-12-15")!!.performClick()
        idle()

        assertTrue(currentFragment() is RecordFragment)
        assertEquals("오늘의 오운완", view<TextView>(R.id.recordTitle).text.toString())
        assertTrue(view<View>(R.id.photoCard).isClickable)
    }

    @Test
    fun 오늘_이후_날짜는_누를수없다() {
        openCalendar()

        assertFalse(dayCell("2026-12-16")!!.isClickable)
    }

    @Test
    fun 아래버튼으로_화면을_바꾸면_뒤로가기_기록이_비워진다() {
        openCalendar()
        dayCell("2026-12-03")!!.performClick()
        idle()

        view<Button>(R.id.recordButton).performClick()
        idle()

        assertEquals(0, activity.supportFragmentManager.backStackEntryCount)
        assertEquals("오늘의 오운완", view<TextView>(R.id.recordTitle).text.toString())
    }

    // ---------- 파노라마 보기 ----------

    @Test
    fun 사진이_없으면_파노라마_대신_안내() {
        openCalendar()

        view<Button>(R.id.panoramaButton).performClick()
        idle()

        assertEquals(activity.getString(R.string.calendar_no_photos), ShadowToast.getTextOfLatestToast())
        assertNull(shadowOf(activity).nextStartedActivity)
    }

    @Test
    fun 사진이_있으면_파노라마_화면을_연다() {
        runBlocking {
            PhotoStore.get(context).save(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888), owner, "2026-12-01")
        }
        openCalendar()

        view<Button>(R.id.panoramaButton).performClick()
        idle()

        assertEquals(PanoramaActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
    }
}
