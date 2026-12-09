package com.example.myapplication01.ui.activity

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.TimePickerDialog
import android.content.Context
import android.content.DialogInterface
import android.content.pm.PackageManager
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.widget.SwitchCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.PlanAlarmEntity
import com.example.myapplication01.data.db.WorkoutPlanEntity
import com.example.myapplication01.reminder.PlanReminder
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.util.Calendar

/** 운동 계획 화면: 운동 여러 개 넣기 · 빼기, 근력은 세트 · 횟수 / 유산소는 분, 그날 알림 켜기 · 시각 · 끄기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PlanActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var originalPlanScope: CoroutineScope
    private var controller: ActivityController<PlanActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val dao get() = db.workoutPlanDao()
    private val date = "2026-12-17" // 목요일, 오늘(12-15) 이후

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { at(15, 12) }
        originalPlanScope = PlanReminder.scope
        PlanReminder.scope = CoroutineScope(Dispatchers.Unconfined)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        PlanReminder.cancelAll(context)
        PlanReminder.scope = originalPlanScope
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    // ---------- 도우미 ----------

    private fun launch(d: String = date) {
        controller = Robolectric.buildActivity(PlanActivity::class.java, PlanActivity.newIntent(context, d)).setup()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()
    private fun plans() = runBlocking { dao.getDay(owner, date) }
    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog

    /** 화면에 보이는 계획 줄: "이름|양" */
    private fun rows(): List<String> {
        val items = view<LinearLayout>(R.id.planItems)
        return (0 until items.childCount).map { i ->
            val row = items.getChildAt(i)
            row.findViewById<TextView>(R.id.planName).text.toString() + "|" + row.findViewById<TextView>(R.id.planAmount).text.toString()
        }
    }

    /** [+ 운동 추가] → 목록에서 label 고르기 → 양 입력 창 */
    private fun choose(label: String): AlertDialog {
        view<Button>(R.id.addPlanButton).performClick()
        idle()
        val list = latestDialog().listView
        val index = (0 until list.adapter.count).first { list.adapter.getItem(it).toString() == label }
        list.performItemClick(null, index, index.toLong())
        idle()
        return latestDialog()
    }

    private fun addStrength(label: String, sets: String, reps: String) {
        val dialog = choose(label)
        dialog.findViewById<EditText>(R.id.planSetsInput)!!.setText(sets)
        dialog.findViewById<EditText>(R.id.planRepsInput)!!.setText(reps)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    private val alarmSwitch get() = view<SwitchCompat>(R.id.planAlarmSwitch)
    private val alarmTime get() = view<Button>(R.id.planAlarmTime)

    private fun scheduled() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == PlanReminder.ACTION_FIRE }
        .map { it.triggerAtTime }

    // ---------- 화면 ----------

    @Test
    fun 날짜와_빈_계획_안내가_보인다() {
        launch()

        assertEquals("12월 17일 (목)", text(R.id.planDateTitle))
        assertEquals("계획한 운동 0개", text(R.id.planCount))
        assertEquals(View.VISIBLE, view<View>(R.id.planEmpty).visibility)
        assertFalse(alarmSwitch.isChecked)
        assertEquals("오전 8:00", alarmTime.text.toString())
        assertFalse(alarmTime.isEnabled)
        assertEquals("켜면 그날 정한 시각에 계획한 운동을 알려 드려요", text(R.id.planAlarmNote))
    }

    @Test
    fun 운동_고르기_목록은_부위와_이름() {
        launch()
        view<Button>(R.id.addPlanButton).performClick()
        idle()

        val dialog = latestDialog()
        val labels = (0 until dialog.listView.adapter.count).map { dialog.listView.adapter.getItem(it).toString() }
        assertTrue(labels.contains("가슴 · 벤치프레스"))
        assertTrue(labels.contains("유산소 · 달리기"))
        assertEquals("가슴", labels.first().substringBefore(" ·")) // 부위 순서대로
        assertEquals("유산소", labels.last().substringBefore(" ·"))
    }

    @Test
    fun 근력은_세트_횟수로_여러개_넣을수_있다() {
        launch()

        addStrength("가슴 · 벤치프레스", "4", "8")
        addStrength("다리 · 스쿼트", "3", "12")

        assertEquals(listOf("벤치프레스|4세트 × 8회", "스쿼트|3세트 × 12회"), rows())
        assertEquals("계획한 운동 2개", text(R.id.planCount))
        assertEquals(View.GONE, view<View>(R.id.planEmpty).visibility)
        assertEquals("'스쿼트' 를 계획에 넣었어요", ShadowToast.getTextOfLatestToast())
        val saved = plans()
        assertEquals(listOf("벤치프레스", "스쿼트"), saved.map { it.exerciseName })
        assertEquals(ExerciseCategory.LEG, saved[1].category)
        assertTrue(saved.all { it.exerciseId != null && it.minutes == null })
    }

    @Test
    fun 양_입력은_기본값이_채워져_있다() {
        launch()
        val dialog = choose("가슴 · 벤치프레스")

        assertEquals("벤치프레스 · 얼마나 할까요?", dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        assertEquals("3", dialog.findViewById<EditText>(R.id.planSetsInput)!!.text.toString())
        assertEquals("10", dialog.findViewById<EditText>(R.id.planRepsInput)!!.text.toString())
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.planCardioRow)!!.visibility)
    }

    @Test
    fun 유산소는_분으로_넣는다() {
        launch()
        val dialog = choose("유산소 · 달리기")
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.planStrengthRow)!!.visibility)
        assertEquals("30", dialog.findViewById<EditText>(R.id.planMinutesInput)!!.text.toString())
        dialog.findViewById<EditText>(R.id.planMinutesInput)!!.setText("45")
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertEquals(listOf("달리기|45분"), rows())
        val p = plans().single()
        assertEquals(45, p.minutes)
        assertEquals(ExerciseCategory.CARDIO, p.category)
    }

    @Test
    fun 값이_잘못되면_창을_닫지_않고_넣지_않는다() {
        launch()
        val dialog = choose("가슴 · 벤치프레스")
        dialog.findViewById<EditText>(R.id.planSetsInput)!!.setText("0")
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertTrue(dialog.isShowing)
        assertEquals("1~99 사이로 입력해 주세요", dialog.findViewById<EditText>(R.id.planSetsInput)!!.error.toString())
        assertTrue(plans().isEmpty())
    }

    @Test
    fun X_를_누르면_계획에서_뺀다() {
        launch()
        addStrength("가슴 · 벤치프레스", "3", "10")
        addStrength("다리 · 스쿼트", "3", "10")

        val first = view<LinearLayout>(R.id.planItems).getChildAt(0)
        assertEquals("벤치프레스 계획에서 빼기", first.findViewById<View>(R.id.planDelete).contentDescription)
        first.findViewById<View>(R.id.planDelete).performClick()
        idle()

        assertEquals(listOf("스쿼트|3세트 × 10회"), rows())
        assertEquals(listOf("스쿼트"), plans().map { it.exerciseName })
    }

    // ---------- 그날 알림 ----------

    @Test
    fun 알림을_켜면_오전8시로_저장되고_예약된다() {
        launch()
        addStrength("가슴 · 벤치프레스", "3", "10")

        alarmSwitch.performClick()
        idle()

        assertEquals(PlanAlarmEntity(owner, date, 8, 0), runBlocking { dao.getAlarm(owner, date) })
        assertTrue(alarmSwitch.isChecked)
        assertTrue(alarmTime.isEnabled)
        assertEquals("12/17 오전 8:00 에 계획한 운동을 알려 드려요", text(R.id.planAlarmNote))
        assertEquals(listOf(at(17, 8)), scheduled())
    }

    @Test
    fun 계획이_없으면_알림을_켜도_예약하지_않고_안내() {
        launch()
        alarmSwitch.performClick()
        idle()

        assertEquals("운동을 넣으면 12/17 오전 8:00 에 알려 드려요", text(R.id.planAlarmNote))
        assertTrue(scheduled().isEmpty())

        addStrength("가슴 · 벤치프레스", "3", "10") // 운동을 넣으면 그때 예약
        assertEquals(listOf(at(17, 8)), scheduled())
    }

    @Test
    fun 시각을_바꾸면_그_시각으로_다시_예약() {
        launch()
        addStrength("가슴 · 벤치프레스", "3", "10")
        alarmSwitch.performClick()
        idle()

        alarmTime.performClick()
        val picker = ShadowDialog.getLatestDialog() as TimePickerDialog
        picker.updateTime(6, 30)
        picker.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertEquals("오전 6:30", alarmTime.text.toString())
        assertEquals(PlanAlarmEntity(owner, date, 6, 30), runBlocking { dao.getAlarm(owner, date) })
        assertEquals(listOf(at(17, 6, 30)), scheduled())
    }

    @Test
    fun 알림을_끄면_지우고_예약도_취소() {
        launch()
        addStrength("가슴 · 벤치프레스", "3", "10")
        alarmSwitch.performClick()
        idle()

        alarmSwitch.performClick()
        idle()

        assertNull(runBlocking { dao.getAlarm(owner, date) })
        assertFalse(alarmTime.isEnabled)
        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 마지막_운동을_빼면_예약이_취소된다() {
        launch()
        addStrength("가슴 · 벤치프레스", "3", "10")
        alarmSwitch.performClick()
        idle()

        view<LinearLayout>(R.id.planItems).getChildAt(0).findViewById<View>(R.id.planDelete).performClick()
        idle()

        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 알림권한을_거부하면_스위치가_다시_꺼진다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        launch()
        alarmSwitch.performClick()

        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(Manifest.permission.POST_NOTIFICATIONS, request.requestedPermissions.single())
        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        idle()

        assertFalse(alarmSwitch.isChecked)
        assertNull(runBlocking { dao.getAlarm(owner, date) })
        assertEquals("알림 권한이 없어 계획 알림을 켤 수 없어요. 설정에서 알림을 허용해 주세요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 저장된_계획과_알림을_다시_열면_보인다() {
        runBlocking {
            dao.insert(WorkoutPlanEntity(ownerId = owner, date = date, exerciseId = null, exerciseName = "데드리프트", category = ExerciseCategory.BACK, sets = 5, reps = 5, createdAt = 1))
            dao.saveAlarm(PlanAlarmEntity(owner, date, 19, 5))
        }
        launch()

        assertEquals(listOf("데드리프트|5세트 × 5회"), rows())
        assertTrue(alarmSwitch.isChecked)
        assertEquals("오후 7:05", alarmTime.text.toString())
    }

    @Test
    fun 다른_날짜의_계획은_보이지_않는다() {
        runBlocking {
            dao.insert(WorkoutPlanEntity(ownerId = owner, date = "2026-12-18", exerciseId = null, exerciseName = "데드리프트", category = ExerciseCategory.BACK, sets = 5, reps = 5, createdAt = 1))
        }
        launch()
        assertTrue(rows().isEmpty())
    }

    @Test
    fun 지난_날짜는_보기만_한다() {
        launch("2026-12-15")

        assertEquals(View.GONE, view<View>(R.id.addPlanButton).visibility)
        assertEquals(View.GONE, view<View>(R.id.planAlarmSection).visibility)
    }
}
