package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.RadioButton
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.graph.DietBarChartView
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
import java.io.File
import java.util.Calendar

/** 2차 6단계: Graph 탭 위 운동 · 아래 식단 — 식단 그래프 (미입력 끼니 채움 · 권장량 · 운동 소모) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GraphDietTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var photoDir: File
    private var controller: ActivityController<MainActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis }
        photoDir = File(context.cacheDir, "graph-diet-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        MealPhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()
    private val dietChart get() = view<DietBarChartView>(R.id.dietChart)
    private val repo get() = DietRepository(db, MealPhotoStore.get(context))

    private fun launchGraph() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        view<TabLayout>(R.id.tabs).getTabAt(1)!!.select()
        idle()
    }

    private fun eat(date: String, type: MealType, kcal: Int) = runBlocking { repo.addItem(owner, date, type, "음식", kcal) }

    @Test
    fun 운동_그래프_아래에_식단_그래프가_함께_보인다() {
        launchGraph()
        assertEquals("12/09 ~ 12/15", text(R.id.periodLabel))
        assertEquals("부위별 운동 세트 수", text(R.id.graphTitle))
        assertEquals("완료 세트 수", text(R.id.rangeLabel))
        assertEquals("하루 섭취 kcal", text(R.id.dietTitle))
        assertEquals("날짜별 섭취 kcal", text(R.id.dietRangeLabel))
        assertEquals(View.VISIBLE, view<View>(R.id.workoutPanel).visibility)
        assertEquals(View.VISIBLE, view<View>(R.id.dietPanel).visibility)

        val workout = view<View>(R.id.workoutPanel)
        val diet = view<View>(R.id.dietPanel)
        assertTrue("식단이 운동 아래", diet.top > workout.top)
        assertEquals(7, view<com.example.myapplication01.ui.graph.CategoryLineChartView>(R.id.chart).data!!.dates.size)
        assertEquals(7, dietChart.data!!.dates.size)
    }

    @Test
    fun 기록이_없으면_빈_안내() {
        launchGraph()

        assertEquals(View.VISIBLE, view<View>(R.id.dietEmpty).visibility)
        assertEquals("이 기간에는 기록한 식단이 없어요", text(R.id.dietSummary))
        assertTrue(dietChart.data!!.filled.all { it == 0 })
    }

    @Test
    fun 입력_안_한_끼니는_권장량으로_채우고_요약한다() {
        eat("2026-12-13", MealType.LUNCH, 600) // 처음 기록. 아침 · 저녁 채움
        // 12-14: 비어 있음 → 세 끼 채움, 12-15(오늘)는 채우지 않음
        runBlocking { repo.setSkipped(owner, "2026-12-15", MealType.BREAKFAST, true) }
        launchGraph()

        val data = dietChart.data!!
        assertEquals(listOf(0, 0, 0, 0, 600, 0, 0), data.actual)
        assertEquals(listOf(0, 0, 0, 0, 594 + 693, 1980, 0), data.filled)
        assertEquals("기록한 날 하루 평균 300 kcal\n입력 안 한 끼니 5개를 권장량으로 채웠어요", text(R.id.dietSummary))
        assertEquals(View.GONE, view<View>(R.id.dietEmpty).visibility)
    }

    @Test
    fun 화면을_연_채로_식단을_넣으면_바로_반영된다() {
        eat("2026-12-14", MealType.LUNCH, 500)
        launchGraph()
        assertEquals(594 + 693, dietChart.data!!.filled[5])
        eat("2026-12-14", MealType.DINNER, 700)
        idle()

        assertEquals(1200, dietChart.data!!.actual[5])
        assertEquals(594, dietChart.data!!.filled[5])
    }

    @Test
    fun 운동_소모는_범례를_눌러_보이고_숨긴다() {
        launchGraph()
        assertFalse(dietChart.showBurned) // 기본은 숨김
        assertEquals(0.35f, view<TextView>(R.id.legendBurned).alpha)

        view<TextView>(R.id.legendBurned).performClick()
        assertTrue(dietChart.showBurned)
        assertEquals(1f, view<TextView>(R.id.legendBurned).alpha)

        view<TextView>(R.id.legendBurned).performClick()
        assertFalse(dietChart.showBurned)
    }

    @Test
    fun 기간을_30일로_바꾸면_주별_하루_평균() {
        eat("2026-12-14", MealType.LUNCH, 1000)
        launchGraph()

        view<RadioButton>(R.id.range30).performClick()
        idle()

        assertEquals("11/16 ~ 12/15", text(R.id.periodLabel))
        assertEquals("주별 하루 평균 kcal", text(R.id.dietRangeLabel))
        assertEquals("주별 완료 세트 수", text(R.id.rangeLabel))
        assertTrue(dietChart.data!!.weekly)
        assertEquals(500, dietChart.data!!.actual.last())
    }

    @Test
    fun 화면을_돌려도_기간과_운동소모_표시가_유지된다() {
        launchGraph()
        view<RadioButton>(R.id.range30).performClick()
        view<TextView>(R.id.legendBurned).performClick()

        controller!!.recreate()
        idle()

        assertTrue(view<RadioButton>(R.id.range30).isChecked)
        assertTrue(dietChart.data!!.weekly)
        assertTrue(dietChart.showBurned)
    }

    @Test
    fun 신체정보가_없으면_채우지_않고_안내한다() {
        eat("2026-12-13", MealType.LUNCH, 600)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 0f, sex = Sex.MALE) } // 이상한 값 → 계산 안 함
        launchGraph()

        assertTrue(dietChart.data!!.filled.all { it == 0 })
        assertEquals("정보 수정에서 신체 정보를 넣으면 권장량 점선과 미입력 끼니 채우기가 보여요", text(R.id.dietNote))
    }
}
