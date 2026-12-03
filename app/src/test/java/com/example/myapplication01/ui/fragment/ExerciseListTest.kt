package com.example.myapplication01.ui.fragment

import kotlinx.coroutines.flow.first
import com.example.myapplication01.ui.activity.TimerActivity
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

    // ---------- 무게 · 유산소 (DB 버전 7) ----------

    private fun row(name: String) = rows().getValue(name)
    private fun <T : View> rowView(name: String, id: Int): T = row(name).findViewById(id)

    @Test
    fun 근력은_세트_횟수_무게칸_유산소는_분칸() {
        assertEquals(View.VISIBLE, rowView<View>("벤치프레스", R.id.strength_inputs).visibility)
        assertEquals(View.GONE, rowView<View>("벤치프레스", R.id.cardio_inputs).visibility)
        assertEquals("", rowView<android.widget.EditText>("벤치프레스", R.id.weight_input).text.toString()) // 기록 없음 → 비움(맨몸)
        assertEquals("맨몸", rowView<android.widget.EditText>("벤치프레스", R.id.weight_input).hint.toString())

        assertEquals(View.GONE, rowView<View>("달리기", R.id.strength_inputs).visibility)
        assertEquals(View.VISIBLE, rowView<View>("달리기", R.id.cardio_inputs).visibility)
        assertEquals("30", rowView<android.widget.EditText>("달리기", R.id.minutes_input).text.toString())
    }

    @Test
    fun 무게칸은_지난_기록의_무게로_채운다() {
        val benchId = runBlocking { db.exerciseDao().observeVisible(owner).first() }.first { it.name == "벤치프레스" }.id
        val runId = runBlocking { db.exerciseDao().observeVisible(owner).first() }.first { it.name == "달리기" }.id
        runBlocking {
            val dao = db.workoutRecordDao()
            dao.insert(record(benchId, "벤치프레스", ExerciseCategory.CHEST, started = 1, weightKg = 50.0))
            dao.insert(record(benchId, "벤치프레스", ExerciseCategory.CHEST, started = 2, weightKg = 62.5)) // 가장 최근
            dao.insert(record(runId, "달리기", ExerciseCategory.CARDIO, started = 3, minutes = 25))
        }
        idle()

        assertEquals("62.5", rowView<android.widget.EditText>("벤치프레스", R.id.weight_input).text.toString())
        assertEquals("25", rowView<android.widget.EditText>("달리기", R.id.minutes_input).text.toString())
    }

    private fun record(id: Long, name: String, category: ExerciseCategory, started: Long, weightKg: Double? = null, minutes: Int = 6) =
        WorkoutRecordEntity(
            ownerId = owner, exerciseId = id, exerciseName = name, category = category, date = "2026-12-01",
            startedAt = started, finishedAt = started + 1, sets = 3, reps = 10, exerciseMs = minutes * 60_000L, restMs = 0, weightKg = weightKg,
        )

    @Test
    fun 무게를_넣고_시작하면_타이머에_무게가_넘어간다() {
        rowView<android.widget.EditText>("벤치프레스", R.id.weight_input).setText("60")
        rowView<View>("벤치프레스", R.id.start_button).performClick()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(TimerActivity::class.java.name, started.component?.className)
        assertEquals(60.0, started.getDoubleExtra("exercise_weight", -1.0), 0.0)
    }

    @Test
    fun 무게를_비우고_시작하면_맨몸() {
        rowView<View>("크런치", R.id.start_button).performClick()

        assertEquals(-1.0, shadowOf(activity).nextStartedActivity.getDoubleExtra("exercise_weight", 0.0), 0.0)
    }

    @Test
    fun 무게가_잘못되면_시작하지_않고_안내() {
        val weight = rowView<android.widget.EditText>("벤치프레스", R.id.weight_input)
        weight.setText("0")
        rowView<View>("벤치프레스", R.id.start_button).performClick()

        assertNull(shadowOf(activity).nextStartedActivity)
        assertEquals("무게는 0.5~500 kg 로 넣거나, 맨몸 운동이면 비워 두세요", weight.error.toString())
    }

    @Test
    fun 유산소는_분을_넣고_시작하면_유산소_타이머() {
        rowView<android.widget.EditText>("달리기", R.id.minutes_input).setText("20")
        rowView<View>("달리기", R.id.start_button).performClick()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(20, started.getIntExtra("exercise_minutes", 0))
        assertEquals("CARDIO", started.getStringExtra("exercise_category"))
        assertEquals(8.0, started.getDoubleExtra("exercise_met", -1.0), 0.0) // 달리기 MET
    }
}
