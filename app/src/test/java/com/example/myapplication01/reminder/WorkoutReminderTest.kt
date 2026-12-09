package com.example.myapplication01.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.ABS
import com.example.myapplication01.data.db.ExerciseCategory.ARM
import com.example.myapplication01.data.db.ExerciseCategory.BACK
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.ExerciseCategory.LEG
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.util.PreferenceManager.ReminderSettings
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.util.Calendar

/** 운동 알림: 예약 시각, 알림 조건, 문구, 알림 띄우기, 재부팅 후 다시 예약 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WorkoutReminderTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var originalScope: CoroutineScope

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    private fun at(month: Int, day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(2026, month, day, hour, minute) }.timeInMillis

    /** 지금 = 2026-12-15 19:00 */
    private val fixedNow get() = at(Calendar.DECEMBER, 15, 19)

    private val notificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { fixedNow }
        originalScope = ReminderReceiver.scope
        ReminderReceiver.scope = CoroutineScope(Dispatchers.Unconfined)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        reminder(ReminderSettings(enabled = true, days = 3, hour = 20, minute = 0, since = "2026-12-01"))
    }

    @After
    fun tearDown() {
        ReminderReceiver.scope = originalScope
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun reminder(settings: ReminderSettings) = PreferenceManager.saveReminder(context, settings)

    private fun insert(date: String, category: ExerciseCategory) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = category.label(androidx.test.core.app.ApplicationProvider.getApplicationContext<android.content.Context>()), category = category, date = date,
                startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
            )
        )
    }

    private fun check() = runBlocking { WorkoutReminder.check(context) }

    private fun posted() = shadowOf(notificationManager).allNotifications

    private fun postedText() = shadowOf(posted().single()).contentText.toString()

    // ---------- 예약 시각 ----------

    @Test
    fun 오늘_그_시각이_아직이면_오늘_지났으면_내일() {
        val now = at(Calendar.DECEMBER, 15, 19)
        assertEquals(at(Calendar.DECEMBER, 15, 20), WorkoutReminder.nextTriggerAt(now, 20, 0))
        assertEquals(at(Calendar.DECEMBER, 16, 7, 30), WorkoutReminder.nextTriggerAt(now, 7, 30))
        // 정확히 그 시각이면 내일 (방금 울린 알람이 다시 예약할 때)
        assertEquals(at(Calendar.DECEMBER, 16, 19), WorkoutReminder.nextTriggerAt(now, 19, 0))
        // 해 넘김
        assertEquals(at(Calendar.JANUARY, 1, 8).let { Calendar.getInstance().apply { timeInMillis = it; add(Calendar.YEAR, 1) }.timeInMillis },
            WorkoutReminder.nextTriggerAt(at(Calendar.DECEMBER, 31, 21), 8, 0))
    }

    @Test
    fun 켜져있으면_정한_시각에_예약되고_끄거나_로그아웃하면_취소() {
        WorkoutReminder.sync(context)
        val alarm = shadowOf(alarmManager).nextScheduledAlarm
        assertNotNull(alarm)
        assertEquals(at(Calendar.DECEMBER, 15, 20), alarm!!.triggerAtTime)
        assertEquals(AlarmManager.RTC_WAKEUP, alarm.type)

        reminder(PreferenceManager.getReminder(context).copy(enabled = false))
        WorkoutReminder.sync(context)
        assertNull(shadowOf(alarmManager).nextScheduledAlarm)

        reminder(PreferenceManager.getReminder(context).copy(enabled = true))
        PreferenceManager.clear(context) // 로그아웃
        WorkoutReminder.sync(context)
        assertNull(shadowOf(alarmManager).nextScheduledAlarm)
    }

    @Test
    fun 다시_예약하면_알람은_하나만() {
        WorkoutReminder.sync(context)
        WorkoutReminder.sync(context)
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size)
    }

    // ---------- 알림 조건 · 문구 ----------

    @Test
    fun 문구는_받침에_맞춰_을_를() {
        assertEquals("운동을 안 한 지 3일이 지났습니다. 오늘은 벤치프레스를 하는 게 어떨까요?", WorkoutReminder.message(context, 3, "벤치프레스"))
        assertEquals("운동을 안 한 지 5일이 지났습니다. 오늘은 렛풀다운을 하는 게 어떨까요?", WorkoutReminder.message(context, 5, "렛풀다운"))
        assertEquals("운동을 안 한 지 4일이 지났습니다. 오늘은 가볍게 운동해 보는 게 어떨까요?", WorkoutReminder.message(context, 4, null))
    }

    @Test
    fun 마지막_운동_후_3일이_지나면_가장_오래쉰_부위의_운동을_추천하는_알림() {
        // 가슴이 가장 오래 쉼 → 벤치프레스 (가슴 운동은 하나뿐)
        insert("2026-12-05", CHEST)
        insert("2026-12-10", BACK); insert("2026-12-10", LEG); insert("2026-12-10", ARM); insert("2026-12-12", ABS)

        val text = check()

        val expected = "운동을 안 한 지 3일이 지났습니다. 오늘은 벤치프레스를 하는 게 어떨까요?"
        assertEquals(expected, text)
        assertEquals(expected, postedText())
        val notification = posted().single()
        assertEquals("오늘은 운동해 볼까요?", shadowOf(notification).contentTitle.toString())
        assertEquals(WorkoutReminder.CHANNEL_ID, notification.channelId)
        assertNotNull(notificationManager.getNotificationChannel(WorkoutReminder.CHANNEL_ID))
        // 누르면 앱 열기 (로그인 화면이 메인으로 보냄)
        val open = shadowOf(notification.contentIntent).savedIntent
        assertEquals(LoginActivity::class.java.name, open.component?.className)
    }

    @Test
    fun 쉰_날이_더_길면_그만큼_표시() {
        insert("2026-12-08", CHEST)
        assertTrue(check()!!.startsWith("운동을 안 한 지 7일이 지났습니다."))
    }

    @Test
    fun 아직_정한_날수가_안됐으면_알림없음() {
        insert("2026-12-13", CHEST) // 2일

        assertNull(check())
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 오늘_운동했으면_알림없음() {
        insert("2026-12-01", CHEST)
        insert("2026-12-15", LEG)

        assertNull(check())
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 날수는_설정대로_1일이면_어제_쉬어도_알림() {
        reminder(PreferenceManager.getReminder(context).copy(days = 1))
        insert("2026-12-14", CHEST)

        assertEquals("운동을 안 한 지 1일이 지났습니다.", check()!!.substringBefore(" 오늘은"))
    }

    @Test
    fun 알림을_껐거나_로그아웃했으면_알림없음() {
        insert("2026-12-01", CHEST)
        reminder(PreferenceManager.getReminder(context).copy(enabled = false))
        assertNull(check())

        reminder(PreferenceManager.getReminder(context).copy(enabled = true))
        PreferenceManager.clear(context)
        assertNull(check())
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 운동기록이_없으면_알림을_켠_날부터_센다() {
        reminder(PreferenceManager.getReminder(context).copy(since = "2026-12-14"))
        assertNull(check()) // 켠 지 1일

        reminder(PreferenceManager.getReminder(context).copy(since = "2026-12-12"))
        assertTrue(check()!!.startsWith("운동을 안 한 지 3일이 지났습니다."))
    }

    @Test
    fun 다른_계정의_기록은_세지_않는다() {
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = "someone-else", exerciseId = null, exerciseName = "가슴", category = CHEST, date = "2026-12-15",
                    startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
                )
            )
        }
        insert("2026-12-10", CHEST)

        assertTrue(check()!!.startsWith("운동을 안 한 지 5일이 지났습니다."))
    }

    @Test
    fun 추천할_운동이_없으면_가볍게_권한다() {
        insert("2026-12-01", CHEST)
        runBlocking { db.exerciseDao().observeVisible(owner).first().forEach { db.exerciseDao().markDeleted(it.id) } }

        assertEquals("운동을 안 한 지 14일이 지났습니다. 오늘은 가볍게 운동해 보는 게 어떨까요?", check())
    }

    @Test
    fun 알림_권한이_없으면_띄우지_않는다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        insert("2026-12-01", CHEST)

        check()

        assertTrue(posted().isEmpty())
    }

    // ---------- 리시버 ----------

    @Test
    fun 알람이_울리면_확인해서_알림을_띄우고_다음날로_다시_예약() {
        insert("2026-12-01", CHEST)
        AppClock.now = { at(Calendar.DECEMBER, 15, 20) } // 알람 시각

        ReminderReceiver().onReceive(context, Intent(WorkoutReminder.ACTION_CHECK))

        assertEquals(1, posted().size)
        assertEquals(at(Calendar.DECEMBER, 16, 20), shadowOf(alarmManager).nextScheduledAlarm!!.triggerAtTime)
    }

    @Test
    fun 재부팅_앱업데이트_후에는_다시_예약만() {
        insert("2026-12-01", CHEST)
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            WorkoutReminder.cancel(context)

            ReminderReceiver().onReceive(context, Intent(action))

            assertEquals(at(Calendar.DECEMBER, 15, 20), shadowOf(alarmManager).nextScheduledAlarm!!.triggerAtTime)
        }
        assertTrue(posted().isEmpty())
    }
}
