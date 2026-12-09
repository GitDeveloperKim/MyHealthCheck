package com.example.myapplication01.ui.activity

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.CoroutineDispatcher
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import kotlinx.coroutines.runBlocking
import com.example.myapplication01.data.profile.BodyProfiles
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
import android.widget.CheckBox
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.MealType.BREAKFAST
import com.example.myapplication01.data.db.MealType.DINNER
import com.example.myapplication01.data.db.MealType.LUNCH
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.util.PreferenceManager.MealAlarm
import com.example.myapplication01.util.PreferenceManager.MealReminderSettings
import com.example.myapplication01.vo.Sex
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
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.util.Calendar

/** 정보 수정 화면의 식사 알림 설정: 전체 스위치 + 끼니마다 켜기 · 시각 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MealReminderSettingsTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var controller: ActivityController<ProfileSetupActivity>? = null
    private val activity get() = controller!!.get()
    private lateinit var originalClock: () -> Long
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { at(15, 12) } // 2026-12-15 12:00
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = "tester@example.com", name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun launchEdit() {
        controller = Robolectric.buildActivity(ProfileSetupActivity::class.java, ProfileSetupActivity.editIntent(context)).setup()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private val section get() = activity.findViewById<View>(R.id.mealReminderSection)
    private val switch get() = activity.findViewById<SwitchCompat>(R.id.mealReminderSwitch)
    private val summary get() = activity.findViewById<TextView>(R.id.mealReminderSummary)

    private fun row(type: MealType): View = activity.findViewById(
        when (type) {
            BREAKFAST -> R.id.mealReminderBreakfast
            LUNCH -> R.id.mealReminderLunch
            else -> R.id.mealReminderDinner
        }
    )
    private fun check(type: MealType) = row(type).findViewById<CheckBox>(R.id.mealCheck)
    private fun time(type: MealType) = row(type).findViewById<Button>(R.id.mealTimeButton)

    private fun scheduled(): Map<MealType, Long> =
        shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms.associate { alarm ->
            val intent = shadowOf(alarm.operation).savedIntent
            MealType.valueOf(intent.getStringExtra(MealReminder.EXTRA_MEAL_TYPE)!!) to alarm.triggerAtTime
        }

    private fun save() {
        activity.findViewById<Button>(R.id.saveButton).performClick()
        idle()
    }

    private fun pickTime(type: MealType, hour: Int, minute: Int) {
        time(type).performClick()
        val dialog = ShadowDialog.getLatestDialog() as TimePickerDialog
        dialog.updateTime(hour, minute)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun 처음_정보입력_화면에는_없다() {
        controller = Robolectric.buildActivity(ProfileSetupActivity::class.java).setup()
        assertEquals(View.GONE, section.visibility)
    }

    @Test
    fun 기본값은_꺼짐_끼니는_모두_체크_아침930_점심130_저녁800() {
        launchEdit()

        assertEquals(View.VISIBLE, section.visibility)
        assertFalse(switch.isChecked)
        assertEquals(listOf("아침", "점심", "저녁"), MealReminder.MEALS.map { check(it).text.toString() })
        assertTrue(MealReminder.MEALS.all { check(it).isChecked })
        assertEquals(listOf("오전 9:30", "오후 1:30", "오후 8:00"), MealReminder.MEALS.map { time(it).text.toString() })
        // 전체가 꺼져 있으면 끼니를 고를 수 없다
        assertTrue(MealReminder.MEALS.none { check(it).isEnabled || time(it).isEnabled })
        assertEquals(View.GONE, summary.visibility)
    }

    @Test
    fun 켜면_끼니를_고를수_있고_안내문구에_켠_끼니만() {
        launchEdit()
        switch.performClick()

        assertTrue(MealReminder.MEALS.all { check(it).isEnabled && time(it).isEnabled })
        assertEquals("아침 오전 9:30 · 점심 오후 1:30 · 저녁 오후 8:00에 그 끼니를 아직 기록하지 않았으면 알려 드려요", summary.text.toString())

        check(BREAKFAST).performClick() // 아침 끄기
        assertFalse(time(BREAKFAST).isEnabled) // 끈 끼니는 시각을 고를 수 없다
        assertEquals("점심 오후 1:30 · 저녁 오후 8:00에 그 끼니를 아직 기록하지 않았으면 알려 드려요", summary.text.toString())

        check(LUNCH).performClick()
        check(DINNER).performClick()
        assertEquals("알림 받을 끼니를 하나 이상 골라 주세요", summary.text.toString())
    }

    @Test
    fun 끼니_시각을_바꾸고_저장하면_저장되고_끼니별로_예약된다() {
        launchEdit()
        switch.performClick()
        pickTime(BREAKFAST, 7, 0)
        pickTime(DINNER, 18, 45)
        check(LUNCH).performClick() // 점심은 끔
        assertEquals("오전 7:00", time(BREAKFAST).text.toString())
        assertEquals("오후 6:45", time(DINNER).text.toString())

        save()

        assertEquals(
            MealReminderSettings(
                enabled = true,
                meals = mapOf(BREAKFAST to MealAlarm(true, 7, 0), LUNCH to MealAlarm(false, 13, 30), DINNER to MealAlarm(true, 18, 45)),
            ),
            PreferenceManager.getMealReminder(context),
        )
        // 아침 7:00 은 지났으므로 내일, 저녁은 오늘, 점심은 예약 없음
        assertEquals(mapOf(BREAKFAST to at(16, 7), DINNER to at(15, 18, 45)), scheduled())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 저장된_설정을_채워서_보여준다() {
        PreferenceManager.saveMealReminder(
            context,
            MealReminderSettings(true, mapOf(BREAKFAST to MealAlarm(false, 8, 0), LUNCH to MealAlarm(true, 12, 5), DINNER to MealAlarm(true, 19, 0))),
        )

        launchEdit()

        assertTrue(switch.isChecked)
        assertEquals(listOf(false, true, true), MealReminder.MEALS.map { check(it).isChecked })
        assertEquals(listOf("오전 8:00", "오후 12:05", "오후 7:00"), MealReminder.MEALS.map { time(it).text.toString() })
        assertFalse(time(BREAKFAST).isEnabled)
    }

    @Test
    fun 끄고_저장하면_모든_끼니_예약이_취소된다() {
        PreferenceManager.saveMealReminder(context, MealReminderSettings(enabled = true))
        launchEdit()
        save()
        assertEquals(3, scheduled().size)

        launchEdit()
        switch.performClick() // 끄기
        save()

        assertFalse(PreferenceManager.getMealReminder(context).enabled)
        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 저장하지_않고_나가면_바뀌지_않는다() {
        launchEdit()
        switch.performClick()
        pickTime(LUNCH, 12, 0)

        activity.onBackPressedDispatcher.onBackPressed()

        assertEquals(MealReminderSettings(), PreferenceManager.getMealReminder(context))
        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 화면을_돌려도_고르던_끼니_시각이_유지된다() {
        launchEdit()
        switch.performClick()
        pickTime(LUNCH, 12, 10)
        check(DINNER).performClick()

        controller!!.recreate()

        assertTrue(switch.isChecked)
        assertEquals("오후 12:10", time(LUNCH).text.toString())
        assertEquals(listOf(true, true, false), MealReminder.MEALS.map { check(it).isChecked })
    }

    @Test
    fun 알림권한을_거부하면_식사_알림_스위치만_다시_꺼진다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        launchEdit()

        switch.performClick()
        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(Manifest.permission.POST_NOTIFICATIONS, request.requestedPermissions.single())
        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(PackageManager.PERMISSION_DENIED))
        idle()

        assertFalse(switch.isChecked)
        assertFalse(activity.findViewById<SwitchCompat>(R.id.reminderSwitch).isChecked)
        assertEquals("알림 권한을 허용해야 식사 알림을 받을 수 있어요", ShadowToast.getTextOfLatestToast())
    }
}
