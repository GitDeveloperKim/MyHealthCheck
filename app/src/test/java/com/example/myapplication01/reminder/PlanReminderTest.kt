package com.example.myapplication01.reminder

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.PlanAlarmEntity
import com.example.myapplication01.data.db.WorkoutPlanEntity
import com.example.myapplication01.data.profile.BodyProfiles
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.fragment.InputFragment
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.bottomnavigation.BottomNavigationView
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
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
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar

/** 운동 계획 알림: 다음 알림 하나만 예약, 계획 · 알림이 있는 날만, 울리면 알림 + 다음 예약, 누르면 Health, 재부팅 · 로그아웃 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PlanReminderTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var originalReceiverScope: CoroutineScope
    private lateinit var originalPlanScope: CoroutineScope

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val dao get() = db.workoutPlanDao()

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis

    private val notificationManager get() = context.getSystemService(NotificationManager::class.java)
    private val alarmManager get() = context.getSystemService(AlarmManager::class.java)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { at(15, 12) } // 2026-12-15 12:00
        originalReceiverScope = ReminderReceiver.scope
        ReminderReceiver.scope = CoroutineScope(Dispatchers.Unconfined)
        originalPlanScope = PlanReminder.scope
        PlanReminder.scope = CoroutineScope(Dispatchers.Unconfined)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        PlanReminder.cancelAll(context)
        PlanReminder.scope = originalPlanScope
        ReminderReceiver.scope = originalReceiverScope
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    // ---------- 도우미 ----------

    private fun plan(date: String, name: String = "벤치프레스", category: ExerciseCategory = ExerciseCategory.CHEST, minutes: Int? = null) =
        runBlocking {
            dao.insert(
                WorkoutPlanEntity(
                    ownerId = owner, date = date, exerciseId = null, exerciseName = name, category = category,
                    sets = if (minutes != null) 1 else 3, reps = if (minutes != null) 0 else 10, minutes = minutes, createdAt = 1,
                )
            )
        }

    private fun alarm(date: String, hour: Int, minute: Int = 0) = runBlocking { dao.saveAlarm(PlanAlarmEntity(owner, date, hour, minute)) }
    private fun sync() = runBlocking { PlanReminder.sync(context) }
    private fun fire(date: String?) = runBlocking { PlanReminder.fire(context, date) }
    private fun posted(): List<Notification> = shadowOf(notificationManager).allNotifications

    /** 걸려 있는 계획 알람: (날짜, 시각) */
    private fun scheduled(): List<Pair<String?, Long>> = shadowOf(alarmManager).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == PlanReminder.ACTION_FIRE }
        .map { shadowOf(it.operation).savedIntent.getStringExtra(PlanReminder.EXTRA_DATE) to it.triggerAtTime }

    // ---------- 예약 ----------

    @Test
    fun 날짜와_시각으로_울릴_시각을_계산한다() {
        assertEquals(at(16, 8), PlanReminder.triggerAt("2026-12-16", 8, 0))
        assertEquals(at(31, 21, 45), PlanReminder.triggerAt("2026-12-31", 21, 45))
    }

    @Test
    fun 계획과_알림이_있는_가장_이른_날_하나만_예약한다() {
        plan("2026-12-20"); alarm("2026-12-20", 9)
        alarm("2026-12-17", 8) // 계획 없음 → 건너뜀
        plan("2026-12-18"); alarm("2026-12-18", 7, 30)
        plan("2026-12-16") // 알림 꺼짐 → 건너뜀

        sync()

        assertEquals(listOf<Pair<String?, Long>>("2026-12-18" to at(18, 7, 30)), scheduled())
    }

    @Test
    fun 오늘_이미_지난_시각은_건너뛴다() {
        plan("2026-12-15"); alarm("2026-12-15", 8) // 오늘 8시 — 이미 지남
        plan("2026-12-19"); alarm("2026-12-19", 8)

        sync()

        assertEquals(listOf<Pair<String?, Long>>("2026-12-19" to at(19, 8)), scheduled())
    }

    @Test
    fun 걸_알림이_없으면_예약을_취소한다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        sync()
        assertEquals(1, scheduled().size)

        runBlocking { dao.deleteAlarm(owner, "2026-12-18") }
        sync()

        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 다른_계정의_계획은_예약하지_않는다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        PreferenceManager.saveUser(context, email = "other@example.com", name = null, photoUrl = null)
        sync()
        assertTrue(scheduled().isEmpty())
    }

    // ---------- 울릴 때 ----------

    @Test
    fun 울리면_그날_계획을_알리고_다음_알림을_건다() {
        plan("2026-12-18")
        plan("2026-12-18", "달리기", ExerciseCategory.CARDIO, minutes = 30)
        alarm("2026-12-18", 8)
        plan("2026-12-20"); alarm("2026-12-20", 9)
        AppClock.now = { at(18, 8) }

        val text = fire("2026-12-18")

        assertEquals("벤치프레스 3세트 × 10회 · 달리기 30분", text)
        val n = posted().single()
        assertEquals("오늘의 운동 계획 2개", n.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("벤치프레스 3세트 × 10회 · 달리기 30분", n.extras.getString(Notification.EXTRA_TEXT))
        assertEquals("• 벤치프레스 3세트 × 10회\n• 달리기 30분", n.extras.getCharSequence(Notification.EXTRA_BIG_TEXT).toString())
        assertEquals(PlanReminder.CHANNEL_ID, n.channelId)
        assertEquals(listOf<Pair<String?, Long>>("2026-12-20" to at(20, 9)), scheduled())
    }

    @Test
    fun 알림을_껐거나_계획을_모두_뺐거나_날짜가_다르면_띄우지_않는다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }

        runBlocking { dao.deleteAlarm(owner, "2026-12-18") }
        assertNull(fire("2026-12-18")) // 알림 끔

        alarm("2026-12-18", 8)
        assertNull(fire("2026-12-17")) // 날짜가 지나 늦게 울림
        assertNull(fire(null))

        runBlocking { dao.getDay(owner, "2026-12-18").forEach { dao.delete(owner, it.id) } }
        assertNull(fire("2026-12-18")) // 계획 없음

        assertTrue(posted().isEmpty())
    }

    @Test
    fun 로그아웃했으면_띄우지_않고_예약도_없다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }
        PreferenceManager.clear(context)

        assertNull(fire("2026-12-18"))
        assertTrue(posted().isEmpty())
        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 알림_권한이_없으면_띄우지_않는다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }

        assertNull(fire("2026-12-18"))
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 리시버가_울린_알람을_받아_알림을_띄운다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }

        ReminderReceiver().onReceive(context, Intent(PlanReminder.ACTION_FIRE).putExtra(PlanReminder.EXTRA_DATE, "2026-12-18"))

        assertEquals("오늘의 운동 계획 1개", posted().single().extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun 재부팅_후에는_다시_예약한다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            PlanReminder.cancel(context)
            assertTrue(scheduled().isEmpty())

            ReminderReceiver().onReceive(context, Intent(action))

            assertEquals(listOf<Pair<String?, Long>>("2026-12-18" to at(18, 8)), scheduled())
        }
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 로그아웃하면_예약과_떠_있는_알림을_지운다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }
        fire("2026-12-18")
        plan("2026-12-19"); alarm("2026-12-19", 8)
        sync()

        PlanReminder.cancelAll(context)

        assertTrue(scheduled().isEmpty())
        assertEquals(0, notificationManager.activeNotifications.size)
    }

    // ---------- 누르면 Health ----------

    @Test
    fun 알림을_누르면_로그인_화면을_거쳐_입력하기의_Health_탭이_열린다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)
        AppClock.now = { at(18, 8) }
        fire("2026-12-18")
        val open = shadowOf(posted().single().contentIntent).savedIntent
        assertEquals(LoginActivity::class.java.name, open.component!!.className)

        val login = Robolectric.buildActivity(LoginActivity::class.java, open).setup().get()
        val main = shadowOf(login).nextStartedActivity
        assertEquals(MainActivity::class.java.name, main.component!!.className)
        assertTrue(main.getBooleanExtra(MainActivity.EXTRA_OPEN_HEALTH, false))

        val controller = Robolectric.buildActivity(MainActivity::class.java, main).setup()
        shadowOf(Looper.getMainLooper()).idle()
        val activity = controller.get()
        assertEquals(R.id.nav_input, activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
        val input = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment
        assertEquals(InputFragment.TAB_HEALTH, input.selectedTab)
        controller.pause().stop().destroy()
    }

    @Test
    fun 앱을_열면_다음_계획_알림을_다시_건다() {
        plan("2026-12-18"); alarm("2026-12-18", 8)

        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(listOf<Pair<String?, Long>>("2026-12-18" to at(18, 8)), scheduled())
        controller.pause().stop().destroy()
    }
}
