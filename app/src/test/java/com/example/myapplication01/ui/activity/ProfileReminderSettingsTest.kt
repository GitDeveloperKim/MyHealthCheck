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
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.Spinner
import android.widget.TextView
import androidx.appcompat.widget.SwitchCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.util.PreferenceManager.ReminderSettings
import com.example.myapplication01.vo.Sex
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

/** 정보 수정 화면의 운동 알림 설정: 며칠 쉬면 · 매일 몇 시에 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProfileReminderSettingsTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private var controller: ActivityController<ProfileSetupActivity>? = null
    private val activity get() = controller!!.get()
    private lateinit var originalClock: () -> Long
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher

    /** 지금 = 2026-12-15 19:00 */
    private val fixedNow = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 19, 0) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { fixedNow }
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
    private val section get() = activity.findViewById<View>(R.id.reminderSection)
    private val switch get() = activity.findViewById<SwitchCompat>(R.id.reminderSwitch)
    private val days get() = activity.findViewById<Spinner>(R.id.reminderDaysSpinner)
    private val time get() = activity.findViewById<Button>(R.id.reminderTimeButton)
    private val summary get() = activity.findViewById<TextView>(R.id.reminderSummary)
    private val alarm get() = shadowOf(context.getSystemService(AlarmManager::class.java)).nextScheduledAlarm

    private fun save() {
        activity.findViewById<Button>(R.id.saveButton).performClick()
        idle()
    }

    private fun pickTime(hour: Int, minute: Int) {
        time.performClick()
        val dialog = ShadowDialog.getLatestDialog() as TimePickerDialog
        dialog.updateTime(hour, minute)
        dialog.getButton(DialogInterface.BUTTON_POSITIVE).performClick()
        idle()
    }

    @Test
    fun 처음_정보입력_화면에는_알림설정이_없다() {
        controller = Robolectric.buildActivity(ProfileSetupActivity::class.java).setup()
        assertEquals(View.GONE, section.visibility)
    }

    @Test
    fun 정보수정_화면_기본값은_꺼짐_3일_오후8시() {
        launchEdit()

        assertEquals(View.VISIBLE, section.visibility)
        assertFalse(switch.isChecked)
        assertEquals("3일", days.selectedItem)
        assertEquals(7, days.adapter.count) // 1~7일
        assertEquals("오후 8:00", time.text.toString())
        // 꺼져 있으면 날 수 · 시각을 고를 수 없다
        assertFalse(days.isEnabled)
        assertFalse(time.isEnabled)
        assertEquals(View.GONE, summary.visibility)
    }

    @Test
    fun 켜면_날수_시각을_고를수_있고_안내문구가_보인다() {
        launchEdit()

        switch.performClick()

        assertTrue(days.isEnabled)
        assertTrue(time.isEnabled)
        assertEquals("운동을 3일 이상 쉬면 매일 오후 8:00에 추천 운동과 함께 알려 드려요", summary.text.toString())
    }

    @Test
    fun 날수와_시각을_바꾸고_저장하면_저장되고_매일_알림이_예약된다() {
        launchEdit()
        switch.performClick()
        days.setSelection(4) // 5일
        idle()
        pickTime(7, 30)
        assertEquals("오전 7:30", time.text.toString())
        assertEquals("운동을 5일 이상 쉬면 매일 오전 7:30에 추천 운동과 함께 알려 드려요", summary.text.toString())

        save()

        val saved = PreferenceManager.getReminder(context)
        assertEquals(ReminderSettings(enabled = true, days = 5, hour = 7, minute = 30, since = "2026-12-15"), saved)
        // 오늘 7:30 은 지났으므로 내일 7:30
        val tomorrow = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 16, 7, 30) }.timeInMillis
        assertEquals(tomorrow, alarm!!.triggerAtTime)
        assertEquals("회원 정보가 수정되었습니다", ShadowToast.getTextOfLatestToast())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 저장된_설정을_채워서_보여준다() {
        PreferenceManager.saveReminder(context, ReminderSettings(enabled = true, days = 2, hour = 21, minute = 5, since = "2026-12-01"))

        launchEdit()

        assertTrue(switch.isChecked)
        assertEquals("2일", days.selectedItem)
        assertEquals("오후 9:05", time.text.toString())
    }

    @Test
    fun 이미_켜져있으면_켠날은_그대로() {
        PreferenceManager.saveReminder(context, ReminderSettings(enabled = true, days = 3, hour = 20, minute = 0, since = "2026-12-01"))
        launchEdit()

        save()

        assertEquals("2026-12-01", PreferenceManager.getReminder(context).since)
    }

    @Test
    fun 끄고_저장하면_알림_예약이_취소된다() {
        PreferenceManager.saveReminder(context, ReminderSettings(enabled = true, since = "2026-12-01"))
        launchEdit()
        save()
        assertTrue(alarm != null)

        launchEdit()
        switch.performClick() // 끄기
        save()

        assertFalse(PreferenceManager.getReminder(context).enabled)
        assertNull(alarm)
    }

    @Test
    fun 저장하지_않고_나가면_바뀌지_않는다() {
        launchEdit()
        switch.performClick()
        pickTime(9, 0)

        activity.onBackPressedDispatcher.onBackPressed()

        assertEquals(ReminderSettings(), PreferenceManager.getReminder(context))
        assertNull(alarm)
    }

    @Test
    fun 알림권한을_거부하면_스위치가_다시_꺼진다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        launchEdit()

        switch.performClick()
        val request = shadowOf(activity).lastRequestedPermission
        assertEquals(Manifest.permission.POST_NOTIFICATIONS, request.requestedPermissions.single())
        shadowOf(activity).grantPermissions() // 아무것도 허용하지 않음
        activity.onRequestPermissionsResult(request.requestCode, request.requestedPermissions, intArrayOf(android.content.pm.PackageManager.PERMISSION_DENIED))
        idle()

        assertFalse(switch.isChecked)
        assertEquals("알림 권한을 허용해야 운동 알림을 받을 수 있어요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 시각_표시() {
        assertEquals("오전 12:00", ProfileSetupActivity.formatTime(0, 0))
        assertEquals("오전 7:05", ProfileSetupActivity.formatTime(7, 5))
        assertEquals("오후 12:30", ProfileSetupActivity.formatTime(12, 30))
        assertEquals("오후 11:59", ProfileSetupActivity.formatTime(23, 59))
    }
}
