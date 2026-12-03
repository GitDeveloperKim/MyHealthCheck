package com.example.myapplication01.ui.fragment

import com.google.android.material.bottomnavigation.BottomNavigationView
import android.content.Context
import android.content.DialogInterface
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.widget.FrameLayout
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.activity.ExerciseDetailActivity
import com.example.myapplication01.ui.activity.ExerciseEditActivity
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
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
import org.robolectric.shadows.ShadowDialog

/** 운동 목록: 오른쪽 아래 [+] 운동 추가, "내 운동" 표시, 휴지통 · 길게 눌러 지우기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExerciseListTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private var myId = 0L

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        PreferenceManager.saveProfile(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE)
        myId = runBlocking {
            db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "레그프레스", category = ExerciseCategory.LEG, description = "하체 머신", imageResName = "ic_muscle_quadriceps_64"))
        }
        runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = "someone-else", name = "남의운동", category = ExerciseCategory.ARM)) }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_input
        idle()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** 목록에 보이는 항목들 (이름 → 항목 뷰) */
    private fun rows(): Map<String, View> {
        val list = activity.findViewById<RecyclerView>(R.id.recycler_view)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(5000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 5000)
        return (0 until list.childCount).map { list.getChildAt(it) }
            .associateBy { it.findViewById<TextView>(R.id.health_name).text.toString() }
    }

    private fun badgeVisible(name: String) = rows().getValue(name).findViewById<View>(R.id.custom_badge).visibility == View.VISIBLE

    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog?

    @Test
    fun 오른쪽아래_플러스버튼을_누르면_추가화면이_열린다() {
        val add = activity.findViewById<View>(R.id.addExerciseButton)
        assertEquals(Gravity.BOTTOM or Gravity.END, (add.layoutParams as FrameLayout.LayoutParams).gravity)
        assertEquals("운동 추가", add.contentDescription)

        add.performClick()

        assertEquals(ExerciseEditActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
    }

    private fun deleteButton(name: String) = rows().getValue(name).findViewById<View>(R.id.delete_button)

    @Test
    fun 운동을_누르면_운동설명_화면이_열린다() {
        rows().getValue("레그프레스").performClick()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(ExerciseDetailActivity::class.java.name, started.component?.className)
        assertEquals(myId, started.getLongExtra("exercise_id", -1))
    }

    @Test
    fun 내운동에만_휴지통_버튼이_보인다() {
        assertEquals(View.VISIBLE, deleteButton("레그프레스").visibility)
        assertEquals("'레그프레스' 지우기", deleteButton("레그프레스").contentDescription)
        assertEquals(View.GONE, deleteButton("벤치프레스").visibility)
    }

    @Test
    fun 휴지통을_누르면_지울지_묻고_지우면_사라진다() {
        deleteButton("레그프레스").performClick()

        val dialog = latestDialog()!!
        assertTrue(dialog.isShowing)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertFalse("레그프레스" in rows())
        assertTrue(runBlocking { db.exerciseDao().getById(myId) }!!.isDeleted)
    }

    @Test
    fun 내가_추가한_운동은_기본운동_뒤에_내운동_표시와_함께_보인다() {
        val names = rows().keys.toList()

        assertEquals("레그프레스", names.last())
        assertTrue(badgeVisible("레그프레스"))
        assertFalse(badgeVisible("벤치프레스"))
        assertFalse("남의운동" in names)
    }

    @Test
    fun 운동을_추가하고_돌아오면_목록에_바로_보인다() {
        runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "케이블 플라이", category = ExerciseCategory.CHEST)) }
        idle()

        assertTrue("케이블 플라이" in rows())
        assertTrue(badgeVisible("케이블 플라이"))
    }

    @Test
    fun 길게_눌러도_지울지_묻는다_지름길() {
        rows().getValue("레그프레스").performLongClick()

        val dialog = latestDialog()
        assertNotNull(dialog)
        assertTrue(dialog!!.isShowing)
    }

    @Test
    fun 지우기를_누르면_목록에서_사라지고_DB에는_숨김으로_남는다() {
        rows().getValue("레그프레스").performLongClick()

        latestDialog()!!.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertFalse("레그프레스" in rows())
        assertTrue(runBlocking { db.exerciseDao().getById(myId) }!!.isDeleted)
    }

    @Test
    fun 취소하면_그대로() {
        rows().getValue("레그프레스").performLongClick()

        latestDialog()!!.getButton(DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()

        assertTrue("레그프레스" in rows())
        assertFalse(runBlocking { db.exerciseDao().getById(myId) }!!.isDeleted)
    }

    @Test
    fun 기본운동은_길게_눌러도_지울수없다() {
        ShadowDialog.reset()

        rows().getValue("벤치프레스").performLongClick()

        assertNull(latestDialog())
    }

    @Test
    fun 운동을_지워도_지난_운동기록은_남는다() {
        val record = WorkoutRecordEntity(
            ownerId = owner, exerciseId = myId, exerciseName = "레그프레스", category = ExerciseCategory.LEG, date = "2026-12-01",
            startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
        )
        runBlocking { db.workoutRecordDao().insert(record) }

        rows().getValue("레그프레스").performLongClick()
        latestDialog()!!.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        val kept = runBlocking { db.workoutRecordDao().getByDate(owner, "2026-12-01") }.single()
        assertEquals("레그프레스", kept.exerciseName)
        assertEquals(myId, kept.exerciseId)
    }
}
