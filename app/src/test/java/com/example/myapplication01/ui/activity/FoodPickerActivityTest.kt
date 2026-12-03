package com.example.myapplication01.ui.activity

import android.app.AlertDialog
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.RadioGroup
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.Calendar

/** 2차 4단계: 음식 넣기 — 목록 검색 · 인분 · 직접 입력 · 최근 음식 · 어제와 같게 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class FoodPickerActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var photoDir: File
    private var controller: ActivityController<FoodPickerActivity>? = null
    private val activity get() = controller!!.get()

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
        photoDir = File(context.cacheDir, "food-picker-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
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

    private fun launch(date: String = today, type: MealType = MealType.LUNCH) {
        controller = Robolectric.buildActivity(FoodPickerActivity::class.java, FoodPickerActivity.newIntent(context, date, type)).setup()
        idle()
    }

    private val list get() = view<RecyclerView>(R.id.foodList)
    private val rows get() = (list.adapter as FoodPickerActivity.FoodPickAdapter).rows

    /** 목록의 n 번째 줄을 누른다 (화면에 보이도록 스크롤 후) */
    private fun clickRow(index: Int) {
        list.scrollToPosition(index)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 1920)
        list.findViewHolderForAdapterPosition(index)!!.itemView.findViewById<View>(R.id.foodRow).performClick()
        idle()
    }

    private fun search(text: String) {
        view<EditText>(R.id.foodSearch).setText(text)
        idle()
    }

    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog
    private fun meal(type: MealType, date: String = today) = runBlocking { db.mealDao().getDay(owner, date) }.firstOrNull { it.meal.mealType == type }
    private val repo get() = DietRepository(db, MealPhotoStore.get(context))
    private fun food(name: String) = FoodCatalog.get(context).foods.single { it.name == name }

    @Test
    fun 연_곳의_끼니가_골라져_있고_날짜를_보여준다() {
        launch(type = MealType.DINNER)

        assertEquals(R.id.mealTypeDinner, view<RadioGroup>(R.id.mealTypeGroup).checkedRadioButtonId)
        assertEquals(MealType.DINNER, activity.mealType)
        assertEquals("2026.12.03 (목)", view<TextView>(R.id.pickerDate).text.toString())
        assertEquals("어제 저녁과 같게", view<Button>(R.id.sameAsYesterdayButton).text.toString())
    }

    @Test
    fun 검색어가_없으면_전체_목록과_출처를_보여준다() {
        launch()

        val catalog = FoodCatalog.get(context)
        assertEquals(FoodPickerActivity.Row.Header("음식 목록 (1인분 kcal)"), rows.first()) // 최근 음식 없음
        assertEquals(catalog.foods.size, rows.count { it is FoodPickerActivity.Row.Food })
        assertTrue((rows.last() as FoodPickerActivity.Row.Header).title.contains("식약처"))
    }

    @Test
    fun 초성으로_찾아서_인분을_고르면_바로_넣는다() {
        launch()

        search("ㄱㅊㅉㄱ")
        assertEquals("김치찌개", (rows.first() as FoodPickerActivity.Row.Food).food.name)
        clickRow(0)
        val dialog = latestDialog()
        assertEquals("1½인분 · 345 kcal", dialog.listView.adapter.getItem(2).toString())
        shadowOf(dialog).clickOnItem(2)
        idle()

        val item = meal(MealType.LUNCH)!!.items.single()
        assertEquals("김치찌개", item.name)
        assertEquals(1.5, item.servings, 0.0)
        assertEquals(345, item.kcal)
        assertEquals(FoodSource.PRESET, item.source)
        assertEquals("점심에 넣음: 김치찌개 1½인분 (345 kcal)", view<TextView>(R.id.addedText).text.toString())
        assertTrue(!activity.isFinishing) // 이어서 더 넣을 수 있다
    }

    @Test
    fun 끼니를_바꾸면_그_끼니에_넣는다() {
        launch()
        view<RadioGroup>(R.id.mealTypeGroup).check(R.id.mealTypeSnack)

        activity.addFood(food("바나나"), 1.0)
        idle()

        assertEquals(listOf("바나나"), meal(MealType.SNACK)!!.items.map { it.name })
        assertEquals(null, meal(MealType.LUNCH))
        assertEquals("어제 간식과 같게", view<Button>(R.id.sameAsYesterdayButton).text.toString())
    }

    @Test
    fun 목록에_없으면_안내하고_직접_입력에_검색어를_채운다() {
        launch()
        search("마라탕")
        assertTrue(rows.isEmpty())
        assertEquals("'마라탕'은(는) 목록에 없어요. [직접 입력]으로 넣어 주세요", view<TextView>(R.id.noResultText).text.toString())

        view<Button>(R.id.manualButton).performClick()
        idle()
        val dialog = latestDialog()
        assertEquals("마라탕", dialog.findViewById<EditText>(R.id.manualFoodName).text.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick() // kcal 없음
        assertTrue(dialog.isShowing)
        dialog.findViewById<EditText>(R.id.manualFoodKcal).setText("650")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()

        val item = meal(MealType.LUNCH)!!.items.single()
        assertEquals("마라탕", item.name)
        assertEquals(650, item.kcal)
        assertEquals(FoodSource.MANUAL, item.source)
    }

    @Test
    fun 직접_입력은_이름이_비면_넣지_않는다() {
        launch()
        view<Button>(R.id.manualButton).performClick()
        idle()
        val dialog = latestDialog()
        dialog.findViewById<EditText>(R.id.manualFoodKcal).setText("100")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()

        assertTrue(dialog.isShowing)
        assertEquals("음식 이름을 넣어 주세요", dialog.findViewById<EditText>(R.id.manualFoodName).error.toString())
        assertEquals(null, meal(MealType.LUNCH))
    }

    @Test
    fun 최근_먹은_음식이_맨_위에_나온다() {
        runBlocking {
            repo.addFood(owner, yesterday, MealType.DINNER, food("라면"), 1.0)
            repo.addItem(owner, yesterday, MealType.DINNER, "엄마표 잡채", 300)
        }
        launch()

        assertEquals(FoodPickerActivity.Row.Header("최근 먹은 음식"), rows[0])
        assertEquals(listOf("엄마표 잡채", "라면"), rows.subList(1, 3).map { (it as FoodPickerActivity.Row.Recent).item.name })

        clickRow(1) // 직접 넣었던 음식은 누르면 그대로 넣음
        assertEquals(300, meal(MealType.LUNCH)!!.items.single().kcal)
    }

    @Test
    fun 어제와_같게() {
        launch()
        view<Button>(R.id.sameAsYesterdayButton).performClick()
        idle()
        assertEquals("어제 점심 기록이 없어요", ShadowToast.getTextOfLatestToast())

        runBlocking {
            repo.addFood(owner, yesterday, MealType.LUNCH, food("짜장면"), 1.0)
            repo.addFood(owner, yesterday, MealType.LUNCH, food("탕수육"), 1.0)
        }
        view<Button>(R.id.sameAsYesterdayButton).performClick()
        idle()

        assertEquals("어제 점심 음식 2개를 넣었어요", ShadowToast.getTextOfLatestToast())
        assertEquals(listOf("짜장면", "탕수육"), meal(MealType.LUNCH)!!.sortedItems.map { it.name })
    }

    @Test
    fun 지난_날짜에도_넣을_수_있고_미래_날짜는_오늘로() {
        launch(date = yesterday)
        activity.addFood(food("라면"), 1.0)
        idle()
        assertEquals(listOf("라면"), meal(MealType.LUNCH, yesterday)!!.items.map { it.name })
        controller!!.pause().stop().destroy()

        launch(date = "2026-12-25")
        assertEquals("2026.12.03 (목)", view<TextView>(R.id.pickerDate).text.toString())
    }

    @Test
    fun 다_넣었어요를_누르면_닫힌다() {
        launch()
        view<Button>(R.id.doneButton).performClick()
        assertTrue(activity.isFinishing)
    }
}
