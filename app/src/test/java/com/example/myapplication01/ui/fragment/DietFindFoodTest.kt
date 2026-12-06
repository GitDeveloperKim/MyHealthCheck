package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import android.app.AlertDialog
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.LinearLayout
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.diet.FoodClassifier
import com.example.myapplication01.data.diet.FoodRecognizer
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

/** 2차 8단계: Diet 화면 — 끼니 사진을 넣으면 음식 후보 3개, 고르면 1인분으로 넣기 (가짜 모델) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class DietFindFoodTest {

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

    /** 가짜 모델: 정해 둔 확률을 돌려준다 */
    private var probabilities = floatArrayOf()
    private val labels = listOf("__background__", "Bibimbap", "Kimchi-jjigae", "Doenjang-jjigae", "Mapo doufu")
    private val map = mapOf("Bibimbap" to listOf("F006", "F007"), "Kimchi-jjigae" to listOf("F045"), "Doenjang-jjigae" to listOf("F046"))
    private var classified = 0

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 3, 12, 30) }.timeInMillis }
        photoDir = File(context.cacheDir, "diet-find-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
        val fake = object : FoodClassifier {
            override val labels = this@DietFindFoodTest.labels
            override fun classify(bitmap: Bitmap): FloatArray {
                classified++
                return probabilities
            }
        }
        FoodRecognizer.setInstanceForTesting(FoodRecognizer(fake, map, FoodCatalog.get(context)))
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        FoodRecognizer.resetForTesting()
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

    private val lunch get() = view<View>(R.id.mealLunch)

    private fun foodLines(): List<String> {
        val list = lunch.findViewById<LinearLayout>(R.id.mealItems)
        return (0 until list.childCount).map { i ->
            val row = list.getChildAt(i)
            row.findViewById<TextView>(R.id.foodName).text.toString() + " | " + row.findViewById<TextView>(R.id.foodKcal).text
        }
    }

    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog?
    private fun items(dialog: AlertDialog) = (0 until dialog.listView.adapter.count).map { dialog.listView.adapter.getItem(it).toString() }

    private fun pickPhoto() {
        val file = File(context.cacheDir, "diet-find.jpg")
        file.writeBytes(PhotoImages.toJpeg(Bitmap.createBitmap(80, 60, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.YELLOW) }))
        val uri = Uri.parse("content://media/picked/find")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { java.io.FileInputStream(file) }
        diet().onPhotoPicked(MealType.LUNCH, uri)
        idle()
    }

    @Test
    fun 사진을_넣으면_음식_후보를_보여주고_고르면_1인분으로_넣는다() {
        probabilities = floatArrayOf(0f, 0.62f, 0.2f, 0.1f, 0f)
        launch()
        pickPhoto()

        val dialog = latestDialog()!!
        assertEquals("사진에서 찾은 음식 (추정)", shadowOf(dialog).title.toString())
        val bibimbap = FoodCatalog.get(context).byCode("F006")!!
        assertEquals(3, dialog.listView.adapter.count)
        assertEquals("비빔밥 · ${bibimbap.serving} ${DietFragment.formatKcal(bibimbap.kcal)} kcal · 62%", items(dialog)[0])
        assertTrue(items(dialog)[1].startsWith("돌솥비빔밥 · "))
        assertTrue(items(dialog)[2].startsWith("김치찌개 · "))

        shadowOf(dialog).clickOnItem(0)
        idle()

        assertEquals(listOf("비빔밥 · 1인분 | ${DietFragment.formatKcal(bibimbap.kcal)} kcal"), foodLines())
        val item = runBlocking { db.mealDao().getDay(owner, today) }.single().items.single()
        assertEquals(FoodSource.PHOTO, item.source)
        assertEquals("F006", item.foodCode)
        assertEquals(1.0, item.servings, 0.0)
        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("점심에 넣음: 비빔밥 1인분"))
    }

    @Test
    fun 자신_없으면_확실하지_않다고_표시() {
        probabilities = floatArrayOf(0f, 0f, 0.2f, 0.1f, 0.6f)
        launch()
        pickPhoto()

        val dialog = latestDialog()!!
        assertEquals("확실하지 않아요 · 맞는 음식이 있으면 고르세요", shadowOf(dialog).title.toString())
        assertEquals(2, dialog.listView.adapter.count)
    }

    @Test
    fun 직접_고르기는_그_끼니의_음식_넣기를_연다() {
        probabilities = floatArrayOf(0f, 0.62f, 0f, 0f, 0f)
        launch()
        pickPhoto()

        latestDialog()!!.getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        idle()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(FoodPickerActivity::class.java.name, started.component!!.className)
        assertEquals("LUNCH", started.getStringExtra("meal_type"))
        assertTrue(foodLines().isEmpty()) // 고르지 않으면 넣지 않는다
    }

    @Test
    fun 사진을_넣었는데_못_찾으면_짧은_안내만() {
        probabilities = floatArrayOf(0.9f, 0f, 0f, 0f, 0.1f)
        launch()
        pickPhoto()

        assertNull(latestDialog())
        assertEquals("사진에서 음식을 알아보지 못했어요. 직접 골라 주세요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 사진_메뉴의_사진으로_음식_찾기() {
        probabilities = floatArrayOf(0.9f, 0f, 0f, 0f, 0f)
        launch()
        pickPhoto()
        assertEquals(1, classified)

        probabilities = floatArrayOf(0f, 0f, 0f, 0.7f, 0f)
        lunch.findViewById<View>(R.id.mealPhotoFrame).performClick()
        idle()
        val menu = latestDialog()!!
        assertEquals(listOf("사진 바꾸기", "사진 빼기", "사진으로 음식 찾기"), items(menu))
        shadowOf(menu).clickOnItem(2)
        idle()

        assertEquals(2, classified)
        assertEquals(listOf("된장찌개"), items(latestDialog()!!).map { it.substringBefore(" · ") })
    }

    @Test
    fun 메뉴에서_찾았는데_못_찾으면_직접_고르기_안내창() {
        probabilities = floatArrayOf(0.9f, 0f, 0f, 0f, 0f)
        launch()
        pickPhoto()
        lunch.findViewById<View>(R.id.mealPhotoFrame).performClick()
        idle()
        shadowOf(latestDialog()!!).clickOnItem(2)
        idle()

        val dialog = latestDialog()!!
        assertEquals("사진에서 음식을 알아보지 못했어요. 직접 골라 주세요", shadowOf(dialog).message.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(FoodPickerActivity::class.java.name, shadowOf(activity).nextStartedActivity.component!!.className)
    }

    @Test
    fun 모델을_쓸_수_없으면_사진만_넣고_메뉴에서_누르면_안내() {
        FoodRecognizer.setInstanceForTesting(null)
        launch()
        pickPhoto()
        assertNull(latestDialog())

        lunch.findViewById<View>(R.id.mealPhotoFrame).performClick()
        idle()
        shadowOf(latestDialog()!!).clickOnItem(2)
        idle()

        assertEquals("이 기기에서는 사진으로 음식 찾기를 쓸 수 없어요", ShadowToast.getTextOfLatestToast())
    }
}
