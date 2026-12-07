package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import androidx.viewpager2.widget.ViewPager2
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.graph.CategoryLineChartView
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar

/** 프로필의 Graph 탭: 최근 7일 / 30일 부위별 완료 세트 수 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GraphFragmentTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    /** 오늘 = 2026-12-15 12:00 */
    private val fixedNow = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { fixedNow }
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    // ---------- 도우미 ----------

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private val chart get() = view<CategoryLineChartView>(R.id.chart)

    private fun openGraph() {
        view<TabLayout>(R.id.tabs).getTabAt(1)!!.select()
        idle()
    }

    private fun insert(date: String, category: ExerciseCategory, sets: Int, name: String = category.label(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>())) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = name, category = category, date = date,
                startedAt = 1L, finishedAt = 2L, sets = sets, reps = 10, exerciseMs = 1L, restMs = 1L,
            )
        )
    }

    private fun legend(category: ExerciseCategory): TextView =
        view<LinearLayout>(R.id.legend).findViewWithTag(category)

    // ---------- 화면 ----------

    @Test
    fun 그래프탭을_누르면_최근7일_그래프가_보인다() {
        openGraph()

        assertEquals(MainFragment.TAB_GRAPH, view<ViewPager2>(R.id.mainPager).currentItem)
        assertTrue(view<RadioButton>(R.id.range7).isChecked)
        assertEquals("완료 세트 수", view<TextView>(R.id.rangeLabel).text.toString())
        assertEquals("12/09 ~ 12/15", view<TextView>(R.id.periodLabel).text.toString())
        assertEquals(7, chart.data!!.dates.size)
        assertEquals("2026-12-15", chart.data!!.dates.last())
    }

    @Test
    fun 기록이_없으면_안내문구() {
        openGraph()

        assertEquals(View.VISIBLE, view<View>(R.id.emptyChart).visibility)
        assertEquals("가슴 0", legend(ExerciseCategory.CHEST).text.toString())
    }

    @Test
    fun 부위별_세트수를_날짜별로_보여준다_세트수가_횟수() {
        insert("2026-12-15", ExerciseCategory.CHEST, 3, "벤치프레스")
        insert("2026-12-15", ExerciseCategory.CHEST, 2, "벤치프레스")
        insert("2026-12-14", ExerciseCategory.LEG, 4, "스쿼트")
        insert("2026-12-01", ExerciseCategory.BACK, 3, "데드리프트") // 7일 밖

        openGraph()

        val data = chart.data!!
        assertEquals(5, data.series.getValue(ExerciseCategory.CHEST).last())
        assertEquals(4, data.series.getValue(ExerciseCategory.LEG)[5])
        assertEquals(View.GONE, view<View>(R.id.emptyChart).visibility)
        assertEquals("가슴 5", legend(ExerciseCategory.CHEST).text.toString())
        assertEquals("다리 4", legend(ExerciseCategory.LEG).text.toString())
        assertEquals("등 0", legend(ExerciseCategory.BACK).text.toString())
        assertEquals("가슴 5세트, 등 0세트, 다리 4세트, 팔 0세트, 배 0세트", chart.contentDescription)
    }

    @Test
    fun 기간을_30일로_바꾸면_달력주별로_묶어서_보여준다() {
        insert("2026-12-01", ExerciseCategory.BACK, 3) // 11/30 주
        insert("2026-12-03", ExerciseCategory.BACK, 2) // 같은 주
        insert("2026-12-15", ExerciseCategory.CHEST, 4) // 이번 주 (12/14~)
        openGraph()

        view<RadioButton>(R.id.range30).performClick()
        idle()

        assertEquals("주별 완료 세트 수", view<TextView>(R.id.rangeLabel).text.toString())
        assertEquals("11/16 ~ 12/15", view<TextView>(R.id.periodLabel).text.toString())
        val data = chart.data!!
        assertTrue(data.weekly)
        assertEquals(listOf("2026-11-16", "2026-11-23", "2026-11-30", "2026-12-07", "2026-12-14"), data.dates)
        assertEquals(listOf(0, 0, 5, 0, 0), data.series[ExerciseCategory.BACK])
        assertEquals(4, data.series.getValue(ExerciseCategory.CHEST).last())
        assertEquals("등 5", legend(ExerciseCategory.BACK).text.toString())
    }

    @Test
    fun 다시_7일로_바꾸면_하루씩() {
        openGraph()
        view<RadioButton>(R.id.range30).performClick()
        idle()

        view<RadioButton>(R.id.range7).performClick()
        idle()

        assertEquals("완료 세트 수", view<TextView>(R.id.rangeLabel).text.toString())
        assertFalse(chart.data!!.weekly)
        assertEquals(7, chart.data!!.dates.size)
    }

    @Test
    fun 운동을_완료하면_그래프에_바로_반영된다() {
        openGraph()

        insert("2026-12-15", ExerciseCategory.ARM, 3)
        idle()

        assertEquals("팔 3", legend(ExerciseCategory.ARM).text.toString())
        assertEquals(3, chart.data!!.series.getValue(ExerciseCategory.ARM).last())
    }

    @Test
    fun 다른사용자_기록은_보이지_않는다() {
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = "someone-else", exerciseId = null, exerciseName = "x", category = ExerciseCategory.CHEST,
                    date = "2026-12-15", startedAt = 1L, finishedAt = 2L, sets = 9, reps = 1, exerciseMs = 1L, restMs = 1L,
                )
            )
        }

        openGraph()

        assertEquals("가슴 0", legend(ExerciseCategory.CHEST).text.toString())
    }

    @Test
    fun 범례를_누르면_그부위_선을_숨기고_다시_누르면_보인다() {
        openGraph()

        legend(ExerciseCategory.CHEST).performClick()
        assertEquals(setOf(ExerciseCategory.CHEST), chart.hiddenCategories)
        assertEquals(0.35f, legend(ExerciseCategory.CHEST).alpha)

        legend(ExerciseCategory.CHEST).performClick()
        assertTrue(chart.hiddenCategories.isEmpty())
        assertEquals(1f, legend(ExerciseCategory.CHEST).alpha)
    }

    @Test
    fun 그래프를_그려도_오류가_나지_않는다() {
        insert("2026-12-15", ExerciseCategory.CHEST, 3)
        insert("2026-12-10", ExerciseCategory.ABS, 21)
        openGraph()

        for (range in listOf(R.id.range7, R.id.range30)) {
            view<RadioButton>(range).performClick()
            idle()
            chart.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
            chart.layout(0, 0, 1000, 600)
            chart.draw(Canvas(Bitmap.createBitmap(1000, 600, Bitmap.Config.ARGB_8888)))
        }
    }

    // ---------- y축: 세트 수 | 볼륨 | 시간 (DB 버전 7) ----------

    private fun insertWith(date: String, category: ExerciseCategory, sets: Int, reps: Int, weightKg: Double?, minutes: Int) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = category.label(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()), category = category, date = date,
                startedAt = 1L, finishedAt = 2L, sets = sets, reps = reps, exerciseMs = minutes * 60_000L, restMs = 0L, weightKg = weightKg,
            )
        )
    }

    private fun pickMetric(id: Int) {
        view<RadioButton>(id).performClick()
        idle()
    }

    @Test
    fun 볼륨을_고르면_무게를_넣은_운동만_세트x횟수x무게() {
        insertWith("2026-12-15", ExerciseCategory.CHEST, 3, 10, 60.0, 6) // 1,800
        insertWith("2026-12-15", ExerciseCategory.ABS, 3, 20, null, 3) // 맨몸 → 볼륨에서 빠짐
        insertWith("2026-12-15", ExerciseCategory.CARDIO, 1, 0, null, 30)
        openGraph()
        assertTrue(view<RadioButton>(R.id.metricSets).isChecked)
        assertEquals("가슴 3", legend(ExerciseCategory.CHEST).text.toString())
        assertEquals(null, view<LinearLayout>(R.id.legend).findViewWithTag<View>(ExerciseCategory.CARDIO)) // 세트 수에는 유산소 없음
        assertEquals(View.GONE, view<View>(R.id.metricNote).visibility)

        pickMetric(R.id.metricVolume)

        assertEquals("부위별 볼륨 (세트 × 횟수 × 무게)", view<TextView>(R.id.graphTitle).text.toString())
        assertEquals("볼륨 kg", view<TextView>(R.id.rangeLabel).text.toString())
        assertEquals(listOf(0, 0, 0, 0, 0, 0, 1800), chart.data!!.series.getValue(ExerciseCategory.CHEST))
        assertEquals("가슴 1.8k", legend(ExerciseCategory.CHEST).text.toString())
        assertEquals("배 0", legend(ExerciseCategory.ABS).text.toString())
        assertEquals(View.VISIBLE, view<View>(R.id.metricNote).visibility)
        assertEquals("볼륨은 무게를 넣은 운동만 더해요 (맨몸 운동 · 유산소 · 무게를 넣기 전 기록은 빠져요)", view<TextView>(R.id.metricNote).text.toString())
    }

    @Test
    fun 시간을_고르면_유산소까지_분으로() {
        insertWith("2026-12-15", ExerciseCategory.CHEST, 3, 10, 60.0, 6)
        insertWith("2026-12-14", ExerciseCategory.CARDIO, 1, 0, null, 30)
        openGraph()

        pickMetric(R.id.metricMinutes)

        assertEquals("운동 시간 (유산소 포함)", view<TextView>(R.id.graphTitle).text.toString())
        assertEquals("운동 시간 (분, 휴식 제외)", view<TextView>(R.id.rangeLabel).text.toString())
        assertEquals("유산소 30", legend(ExerciseCategory.CARDIO).text.toString())
        assertEquals("가슴 6", legend(ExerciseCategory.CHEST).text.toString())
        assertEquals(listOf(0, 0, 0, 0, 0, 30, 0), chart.data!!.series.getValue(ExerciseCategory.CARDIO))
    }

    @Test
    fun 무게를_넣은_기록이_없으면_볼륨에_안내() {
        insertWith("2026-12-15", ExerciseCategory.ABS, 3, 20, null, 3)
        openGraph()
        assertEquals(View.GONE, view<View>(R.id.emptyChart).visibility)

        pickMetric(R.id.metricVolume)

        assertEquals(View.VISIBLE, view<View>(R.id.emptyChart).visibility)
        assertEquals("이 기간에는 무게를 넣은 운동 기록이 없어요", view<TextView>(R.id.emptyChart).text.toString())
    }

    @Test
    fun 고른_y축은_화면을_돌려도_유지된다() {
        insertWith("2026-12-15", ExerciseCategory.CHEST, 3, 10, 60.0, 6)
        openGraph()
        pickMetric(R.id.metricVolume)

        controller.recreate()
        idle()
        openGraph()

        assertTrue(view<RadioButton>(R.id.metricVolume).isChecked)
        assertEquals("가슴 1.8k", legend(ExerciseCategory.CHEST).text.toString())
    }
}
