package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.bottomnavigation.BottomNavigationView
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

/** 2차 7단계: 달력의 식단 기록 표시 + 기록 보기의 식단 요약 카드 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DietLinksTest {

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
        photoDir = File(context.cacheDir, "diet-links-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PhotoStore.setInstanceForTesting(PhotoStore(photoDir, FakeCipher(), db.dailyPhotoDao()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        MealPhotoStore.setInstanceForTesting(null)
        PhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    // ---------- 도우미 ----------

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()
    private val repo get() = DietRepository(db, MealPhotoStore.get(context))
    private val bottomNav get() = view<BottomNavigationView>(R.id.bottomNav)

    private fun launch() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    private fun openCalendar() {
        launch()
        view<TabLayout>(R.id.tabs).getTabAt(2)!!.select()
        idle()
    }

    private fun openRecords() {
        launch()
        bottomNav.selectedItemId = R.id.nav_records
        idle()
    }

    private fun eat(date: String, type: MealType, kcal: Int) = runBlocking { repo.addItem(owner, date, type, "음식", kcal) }
    private fun skip(date: String, type: MealType) = runBlocking { repo.setSkipped(owner, date, type, true) }
    private fun workout(date: String) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = date,
                startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
            )
        )
    }

    private fun dayCell(date: String): View {
        val grid = view<RecyclerView>(R.id.dayGrid)
        grid.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(3000, View.MeasureSpec.AT_MOST))
        grid.layout(0, 0, 1080, grid.measuredHeight)
        return (0 until grid.childCount).map { grid.getChildAt(it) }.first { it.contentDescription == date }
    }

    private fun dots(date: String): Pair<Boolean, Boolean> {
        val cell = dayCell(date)
        return (cell.findViewById<View>(R.id.dayDot).visibility == View.VISIBLE) to
            (cell.findViewById<View>(R.id.dietDot).visibility == View.VISIBLE)
    }

    // ---------- 달력 ----------

    @Test
    fun 달력에_식단_기록한_날은_초록_점_운동한_날은_주황_점() {
        workout("2026-12-01")
        eat("2026-12-02", MealType.LUNCH, 500)
        workout("2026-12-03"); eat("2026-12-03", MealType.DINNER, 700)
        skip("2026-12-04", MealType.BREAKFAST) // "안 먹음"만 있어도 기록한 날
        openCalendar()

        assertEquals(true to false, dots("2026-12-01"))
        assertEquals(false to true, dots("2026-12-02"))
        assertEquals(true to true, dots("2026-12-03"))
        assertEquals(false to true, dots("2026-12-04"))
        assertEquals(false to false, dots("2026-12-05"))
        assertEquals("이번 달 운동 2일 · 식단 3일", text(R.id.monthSummary))
    }

    @Test
    fun 다른_달_식단과_다른_계정_식단은_세지_않는다() {
        eat("2026-11-30", MealType.LUNCH, 500)
        runBlocking { repo.addItem(OwnerId.of("other@example.com"), "2026-12-02", MealType.LUNCH, "음식", 500) }
        openCalendar()

        assertEquals("이번 달 운동 0일 · 식단 0일", text(R.id.monthSummary))
        assertEquals(false to false, dots("2026-12-02"))
    }

    @Test
    fun 달력을_연_채로_식단을_넣으면_바로_점이_찍힌다() {
        openCalendar()
        assertEquals(false to false, dots("2026-12-15"))

        eat("2026-12-15", MealType.BREAKFAST, 300)
        idle()

        assertEquals(false to true, dots("2026-12-15"))
        assertEquals("이번 달 운동 0일 · 식단 1일", text(R.id.monthSummary))

        workout("2026-12-15") // 식단 저장 뒤에도 운동 점이 이어서 반영된다
        idle()

        assertEquals(true to true, dots("2026-12-15"))
        assertEquals("이번 달 운동 1일 · 식단 1일", text(R.id.monthSummary))
    }

    // ---------- 기록 보기 ----------

    @Test
    fun 기록_보기_식단_카드_기록이_없으면_안내() {
        openRecords()

        assertEquals("", text(R.id.dietCardTotal))
        assertEquals("아직 오늘 식단 기록이 없어요", text(R.id.dietCardMeals))
        assertEquals(View.VISIBLE, view<View>(R.id.dietCardGo).visibility)
    }

    @Test
    fun 기록_보기_식단_카드는_합계와_끼니별_kcal() {
        eat("2026-12-15", MealType.SNACK, 150)
        eat("2026-12-15", MealType.LUNCH, 920)
        eat("2026-12-15", MealType.BREAKFAST, 400)
        skip("2026-12-15", MealType.DINNER)
        eat("2026-12-14", MealType.LUNCH, 999) // 다른 날은 제외
        openRecords()

        assertEquals("1,470 kcal", text(R.id.dietCardTotal))
        assertEquals("아침 400 · 점심 920 · 저녁 안 먹음 · 간식 150", text(R.id.dietCardMeals))
    }

    @Test
    fun 기록_보기를_연_채로_식단을_넣으면_바로_반영() {
        openRecords()
        eat("2026-12-15", MealType.LUNCH, 600)
        idle()

        assertEquals("600 kcal", text(R.id.dietCardTotal))
        assertEquals("점심 600", text(R.id.dietCardMeals))
    }

    @Test
    fun 식단_카드를_누르면_입력하기의_Diet_탭() {
        openRecords()
        view<View>(R.id.dietCard).performClick()
        idle()

        assertEquals(R.id.nav_input, bottomNav.selectedItemId)
        val input = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment
        assertEquals(InputFragment.TAB_DIET, input.selectedTab)
        assertEquals(1, view<TabLayout>(R.id.inputTabs).selectedTabPosition)
    }

    @Test
    fun Diet_탭으로_간_뒤_다른_탭을_다녀오면_입력하기는_다시_Health_부터() {
        openRecords()
        view<View>(R.id.dietCard).performClick()
        idle()
        bottomNav.selectedItemId = R.id.nav_profile
        idle()
        bottomNav.selectedItemId = R.id.nav_input
        idle()

        val input = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment
        assertEquals(InputFragment.TAB_HEALTH, input.selectedTab)
    }

    @Test
    fun 달력에서_지난_날짜를_열면_그날_식단과_식단_고치기() {
        eat("2026-12-03", MealType.DINNER, 700)
        openCalendar()
        dayCell("2026-12-03").performClick()
        idle()

        assertEquals("700 kcal", text(R.id.dietCardTotal))
        assertEquals("저녁 700", text(R.id.dietCardMeals))
        assertEquals(View.VISIBLE, view<View>(R.id.dietCardGo).visibility)
        assertEquals("식단 고치기 ›", text(R.id.dietCardGo))
        assertTrue(view<View>(R.id.dietCard).isClickable)
    }

    @Test
    fun 지난_날짜에_식단이_없으면_이날은_없다고_하고_식단_입력() {
        workout("2026-12-03")
        openCalendar()
        dayCell("2026-12-03").performClick()
        idle()

        assertEquals("이날은 식단 기록이 없어요", text(R.id.dietCardMeals))
        assertEquals("식단 입력 ›", text(R.id.dietCardGo))
    }

    @Test
    fun 지난_날짜_식단_카드를_누르면_그날_Diet_화면이_열리고_뒤로가면_그날_기록() {
        eat("2026-12-03", MealType.DINNER, 700)
        openCalendar()
        dayCell("2026-12-03").performClick()
        idle()
        view<View>(R.id.dietCard).performClick()
        idle()

        val diet = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as DietFragment
        assertEquals("2026-12-03", diet.shownDate)
        assertEquals("700 kcal", text(R.id.dietTotal))
        assertTrue(text(R.id.dietDate), text(R.id.dietDate).startsWith("2026.12.03"))

        // 그날 식단을 고치면(음식 넣기) 그날에 저장된다
        eat("2026-12-03", MealType.LUNCH, 300)
        idle()
        assertEquals("1,000 kcal", text(R.id.dietTotal))

        activity.onBackPressedDispatcher.onBackPressed()
        idle()
        assertTrue(activity.supportFragmentManager.findFragmentById(R.id.fragment_view) is RecordFragment)
        assertEquals("1,000 kcal", text(R.id.dietCardTotal))
    }

    @Test
    fun 식단_화면은_미래_날짜로_열지_않는다() {
        launch()
        activity.supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, DietFragment.newInstance("2026-12-20"))
            .commitNow()
        idle()
        assertEquals("2026-12-15", (activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as DietFragment).shownDate)
    }
}
