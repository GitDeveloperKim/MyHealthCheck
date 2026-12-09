package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.data.photo.PhotoImages
import com.example.myapplication01.ui.activity.FoodPickerActivity
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.Calendar

/** 2차 4단계: 입력하기 > Diet — 날짜 · 합계 · 끼니 카드 · 안 먹음 · 음식 고치기 / 지우기 · 사진 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DietFragmentTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var photoDir: File
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val today = "2026-12-03"
    private val yesterday = "2026-12-02"

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 3, 12, 30) }.timeInMillis }
        photoDir = File(context.cacheDir, "diet-fragment-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        MealPhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private fun launch() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_input
        idle()
        view<ViewPager2>(R.id.inputPager).setCurrentItem(InputFragment.TAB_DIET, false)
        idle()
    }

    private fun diet(): DietFragment {
        val input = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment
        return input.childFragmentManager.fragments.filterIsInstance<DietFragment>().single()
    }

    private fun section(type: MealType): View = view(
        when (type) {
            MealType.BREAKFAST -> R.id.mealBreakfast
            MealType.LUNCH -> R.id.mealLunch
            MealType.DINNER -> R.id.mealDinner
            MealType.SNACK -> R.id.mealSnack
        }
    )

    private fun text(type: MealType, id: Int) = section(type).findViewById<TextView>(id).text.toString()
    private fun visible(type: MealType, id: Int) = section(type).findViewById<View>(id).visibility == View.VISIBLE
    private fun foodLines(type: MealType): List<String> {
        val list = section(type).findViewById<LinearLayout>(R.id.mealItems)
        return (0 until list.childCount).map { i ->
            val row = list.getChildAt(i)
            row.findViewById<TextView>(R.id.foodName).text.toString() + " | " + row.findViewById<TextView>(R.id.foodKcal).text
        }
    }

    private fun foodRow(type: MealType, index: Int) = section(type).findViewById<LinearLayout>(R.id.mealItems).getChildAt(index)

    private val repo get() = DietRepository(db, MealPhotoStore.get(context))
    private fun food(name: String) = FoodCatalog.get(context).foods.single { it.name == name }
    private fun add(date: String, type: MealType, name: String, servings: Double = 1.0) =
        runBlocking { repo.addFood(owner, date, type, food(name), servings) }

    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog

    @Test
    fun 처음엔_오늘이고_네_끼니가_비어있다() {
        launch()

        assertEquals("오늘 · 2026.12.03 (목)", view<TextView>(R.id.dietDate).text.toString())
        assertEquals("0 kcal", view<TextView>(R.id.dietTotal).text.toString())
        assertFalse(view<Button>(R.id.nextDayButton).isEnabled) // 미래로는 못 감
        assertEquals(listOf("아침", "점심", "저녁", "간식"), MealType.values().map { text(it, R.id.mealTitle) })
        MealType.values().forEach {
            assertEquals("아직 입력 안 함", text(it, R.id.mealStatus))
            assertEquals("", text(it, R.id.mealKcal))
        }
        // 안 먹었어요: 아침 · 점심 · 저녁만 (간식은 원래 안 채움)
        assertEquals(listOf(true, true, true, false), MealType.values().map { visible(it, R.id.skipButton) })
    }

    @Test
    fun 넣은_음식과_끼니별_합계_하루_합계를_보여준다() {
        add(today, MealType.LUNCH, "김치찌개")
        add(today, MealType.LUNCH, "쌀밥", 1.5)
        add(today, MealType.SNACK, "바나나")
        launch()

        assertEquals(listOf("김치찌개 · 1인분 | 230 kcal", "쌀밥 · 1½인분 | 473 kcal"), foodLines(MealType.LUNCH))
        assertEquals("703 kcal", text(MealType.LUNCH, R.id.mealKcal))
        assertFalse(visible(MealType.LUNCH, R.id.mealStatus))
        assertFalse(visible(MealType.LUNCH, R.id.skipButton)) // 음식이 있으면 안 먹음 불가
        assertEquals("813 kcal", view<TextView>(R.id.dietTotal).text.toString())
        assertEquals("아직 입력 안 함", text(MealType.DINNER, R.id.mealStatus))
    }

    @Test
    fun 화면을_연_채로_음식을_넣으면_바로_반영된다() {
        launch()
        add(today, MealType.DINNER, "삼겹살 구이")
        idle()

        assertEquals(listOf("삼겹살 구이 · 1인분 | 690 kcal"), foodLines(MealType.DINNER))
        assertEquals("690 kcal", view<TextView>(R.id.dietTotal).text.toString())
    }

    @Test
    fun 안먹었어요를_누르면_0kcal_로_기록되고_다시_누르면_취소() {
        launch()
        val skip = section(MealType.BREAKFAST).findViewById<Button>(R.id.skipButton)

        skip.performClick()
        idle()
        assertEquals("안 먹었어요", text(MealType.BREAKFAST, R.id.mealStatus))
        assertEquals("0 kcal", text(MealType.BREAKFAST, R.id.mealKcal))
        assertEquals("안 먹음 취소", skip.text.toString())
        assertTrue(runBlocking { db.mealDao().getMeal(owner, today, MealType.BREAKFAST) }!!.skipped)

        skip.performClick()
        idle()
        assertEquals("아직 입력 안 함", text(MealType.BREAKFAST, R.id.mealStatus))
        assertEquals("안 먹었어요", skip.text.toString())
        assertNull(runBlocking { db.mealDao().getMeal(owner, today, MealType.BREAKFAST) })
    }

    @Test
    fun 전날로_가면_그날_기록을_보고_오늘로_돌아올_수_있다() {
        add(yesterday, MealType.DINNER, "라면")
        launch()

        view<Button>(R.id.prevDayButton).performClick()
        idle()
        assertEquals("어제 · 2026.12.02 (수)", view<TextView>(R.id.dietDate).text.toString())
        assertEquals(listOf("라면 · 1인분 | 500 kcal"), foodLines(MealType.DINNER))
        assertTrue(view<Button>(R.id.nextDayButton).isEnabled)
        assertEquals(yesterday, diet().shownDate)

        view<Button>(R.id.prevDayButton).performClick()
        idle()
        assertEquals("2026.12.01 (화)", view<TextView>(R.id.dietDate).text.toString())

        view<Button>(R.id.nextDayButton).performClick()
        view<Button>(R.id.nextDayButton).performClick()
        view<Button>(R.id.nextDayButton).performClick() // 오늘 다음으로는 안 감
        idle()
        assertEquals(today, diet().shownDate)
        assertTrue(foodLines(MealType.DINNER).isEmpty())
    }

    @Test
    fun 음식을_누르면_인분을_바꿀_수_있다() {
        add(today, MealType.LUNCH, "김치찌개")
        launch()

        foodRow(MealType.LUNCH, 0).performClick()
        idle()
        val dialog = latestDialog()
        assertEquals(4, dialog.listView.adapter.count) // ½ · 1 · 1½ · 2
        assertEquals("2인분 · 460 kcal", dialog.listView.adapter.getItem(3).toString())
        shadowOf(dialog).clickOnItem(3)
        idle()

        assertEquals(listOf("김치찌개 · 2인분 | 460 kcal"), foodLines(MealType.LUNCH))
    }

    @Test
    fun 음식을_지우면_끼니가_다시_비고_알려준다() {
        add(today, MealType.LUNCH, "김치찌개")
        launch()

        foodRow(MealType.LUNCH, 0).performClick()
        idle()
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()

        assertTrue(foodLines(MealType.LUNCH).isEmpty())
        assertEquals("아직 입력 안 함", text(MealType.LUNCH, R.id.mealStatus))
        assertEquals("'김치찌개'을(를) 지웠어요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 직접_넣은_음식은_이름과_kcal_를_고친다() {
        runBlocking { repo.addItem(owner, today, MealType.DINNER, "마라탕", 650) }
        launch()

        foodRow(MealType.DINNER, 0).performClick()
        idle()
        val dialog = latestDialog()
        val kcal = dialog.findViewById<EditText>(R.id.manualFoodKcal)
        assertEquals("650", kcal.text.toString())
        kcal.setText("")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        assertTrue(dialog.isShowing) // 잘못된 값이면 닫히지 않음
        assertEquals("0 ~ 5000 사이 숫자로 넣어 주세요", kcal.error.toString())

        kcal.setText("720")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(listOf("마라탕 · 1인분 | 720 kcal"), foodLines(MealType.DINNER))
    }

    private fun pickedImage(): Uri {
        val file = File(context.cacheDir, "diet-picked.jpg")
        file.writeBytes(PhotoImages.toJpeg(Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }))
        val uri = Uri.parse("content://media/picked/diet")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { java.io.FileInputStream(file) }
        return uri
    }

    @Test
    fun 사진만_넣으면_음식_입력_필요로_보이고_빼면_다시_빈다() {
        launch()

        diet().onPhotoPicked(MealType.LUNCH, pickedImage())
        idle()
        assertTrue(visible(MealType.LUNCH, R.id.mealPhoto))
        assertFalse(visible(MealType.LUNCH, R.id.mealPhotoPlaceholder))
        assertEquals("음식 입력 필요", text(MealType.LUNCH, R.id.mealStatus))
        assertFalse(visible(MealType.LUNCH, R.id.skipButton))

        // 사진이 있으면 누를 때 바꾸기 · 빼기
        section(MealType.LUNCH).findViewById<View>(R.id.mealPhotoFrame).performClick()
        idle()
        val dialog = latestDialog()
        assertEquals("사진 빼기", dialog.listView.adapter.getItem(1).toString())
        shadowOf(dialog).clickOnItem(1)
        idle()

        assertFalse(visible(MealType.LUNCH, R.id.mealPhoto))
        assertEquals("아직 입력 안 함", text(MealType.LUNCH, R.id.mealStatus))
        assertTrue(photoDir.walkTopDown().none { it.isFile })
    }

    @Test
    fun 음식_버튼은_그_끼니로_더하기_버튼은_지금_시각의_끼니로_음식넣기를_연다() {
        launch()

        section(MealType.DINNER).findViewById<Button>(R.id.addFoodButton).performClick()
        var started = shadowOf(activity).nextStartedActivity
        assertEquals(FoodPickerActivity::class.java.name, started.component!!.className)
        assertEquals("DINNER", started.getStringExtra("meal_type"))
        assertEquals(today, started.getStringExtra("date"))

        view<View>(R.id.addFoodFab).performClick() // 12:30 → 점심
        started = shadowOf(activity).nextStartedActivity
        assertEquals("LUNCH", started.getStringExtra("meal_type"))

        view<Button>(R.id.prevDayButton).performClick()
        idle()
        view<View>(R.id.addFoodFab).performClick()
        assertEquals(yesterday, shadowOf(activity).nextStartedActivity.getStringExtra("date")) // 보고 있는 날짜에 넣음
    }

    @Test
    fun 다른_계정의_식단은_보이지_않는다() {
        runBlocking { repo.addFood("someone-else", today, MealType.LUNCH, food("라면"), 1.0) }
        launch()

        assertTrue(foodLines(MealType.LUNCH).isEmpty())
        assertEquals("0 kcal", view<TextView>(R.id.dietTotal).text.toString())
    }

    @Test
    fun 권장섭취량_대비_막대() {
        add(today, MealType.LUNCH, "김치찌개")
        add(today, MealType.LUNCH, "쌀밥", 1.5)
        launch()

        // 30세 남성 175cm 70kg, 최근 7일 운동 없음 → 약 1,980 kcal
        assertEquals("권장 약 1,980 kcal 중 36%", view<TextView>(R.id.dietGoalText).text.toString()) // 703 / 1,980
        assertEquals(36, view<android.widget.ProgressBar>(R.id.dietGoalBar).progress)

        add(today, MealType.DINNER, "삼계탕", 2.0) // + 1,840 → 128%
        idle()
        assertEquals("권장 약 1,980 kcal 중 128%", view<TextView>(R.id.dietGoalText).text.toString())
        assertEquals(100, view<android.widget.ProgressBar>(R.id.dietGoalBar).progress)
    }

    @Test
    fun 권장량은_보고_있는_날까지_7일_운동으로_정한다() {
        runBlocking {
            db.workoutRecordDao().insert(
                com.example.myapplication01.data.db.WorkoutRecordEntity(
                    ownerId = owner, exerciseId = null, exerciseName = "스쿼트", category = com.example.myapplication01.data.db.ExerciseCategory.LEG,
                    date = today, startedAt = 1, finishedAt = 2, sets = 3, reps = 10, exerciseMs = 60_000, restMs = 0,
                )
            )
        }
        launch()
        assertEquals("권장 약 2,270 kcal 중 0%", view<TextView>(R.id.dietGoalText).text.toString()) // 오늘 운동 → × 1.375

        view<Button>(R.id.prevDayButton).performClick()
        idle()
        assertEquals("권장 약 1,980 kcal 중 0%", view<TextView>(R.id.dietGoalText).text.toString()) // 어제까지는 운동 없음
    }
}
