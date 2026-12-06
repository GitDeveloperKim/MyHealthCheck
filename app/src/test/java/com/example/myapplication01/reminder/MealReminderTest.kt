package com.example.myapplication01.reminder

import com.example.myapplication01.data.profile.BodyProfiles
import android.Manifest
import android.app.AlarmManager
import android.app.Application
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
import com.example.myapplication01.data.db.MealEntity
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.MealType.BREAKFAST
import com.example.myapplication01.data.db.MealType.DINNER
import com.example.myapplication01.data.db.MealType.LUNCH
import com.example.myapplication01.data.db.MealType.SNACK
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.fragment.InputFragment
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.util.PreferenceManager.MealAlarm
import com.example.myapplication01.util.PreferenceManager.MealReminderSettings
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
import java.io.File
import java.util.Calendar

/** 식사 알림: 끼니별 예약, 빈 끼니에만 알림, 문구, 누르면 Diet, 기록하면 알림 지우기, 재부팅 후 다시 예약 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class MealReminderTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var originalScope: CoroutineScope
    private lateinit var photoDir: File

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val today = "2026-12-15"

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
        AppClock.now = { at(15, 13, 30) } // 점심 알림 시각
        originalScope = ReminderReceiver.scope
        ReminderReceiver.scope = CoroutineScope(Dispatchers.Unconfined)
        photoDir = File(context.cacheDir, "meal-reminder-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
        settings(MealReminderSettings(enabled = true))
    }

    @After
    fun tearDown() {
        ReminderReceiver.scope = originalScope
        MealPhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    // ---------- 도우미 ----------

    private fun settings(s: MealReminderSettings) = PreferenceManager.saveMealReminder(context, s)
    private val repo get() = DietRepository(db, MealPhotoStore.get(context))
    private fun eat(type: MealType, date: String = today) = runBlocking { repo.addItem(owner, date, type, "김밥", 480) }
    private fun check(type: MealType) = runBlocking { MealReminder.check(context, type) }
    private fun posted() = shadowOf(notificationManager).allNotifications
    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /** 끼니별로 예약된 알람 시각 */
    private fun scheduled(): Map<MealType, Long> = shadowOf(alarmManager).scheduledAlarms.associate { alarm ->
        val intent = shadowOf(alarm.operation).savedIntent
        MealType.valueOf(intent.getStringExtra(MealReminder.EXTRA_MEAL_TYPE)!!) to alarm.triggerAtTime
    }

    private fun receive(type: MealType) =
        ReminderReceiver().onReceive(context, Intent(MealReminder.ACTION_CHECK).putExtra(MealReminder.EXTRA_MEAL_TYPE, type.name))

    // ---------- 예약 ----------

    @Test
    fun 기본은_꺼짐_아침930_점심130_저녁800() {
        PreferenceManager.saveUser(context, email = "new@example.com", name = "새 사람", photoUrl = null)
        val s = PreferenceManager.getMealReminder(context)
        assertEquals(false, s.enabled)
        assertEquals(
            mapOf(BREAKFAST to MealAlarm(true, 9, 30), LUNCH to MealAlarm(true, 13, 30), DINNER to MealAlarm(true, 20, 0)),
            s.meals,
        )
    }

    @Test
    fun 켜면_끼니마다_알람이_따로_예약되고_지난_시각은_내일() {
        AppClock.now = { at(15, 12) }
        MealReminder.sync(context)

        assertEquals(mapOf(BREAKFAST to at(16, 9, 30), LUNCH to at(15, 13, 30), DINNER to at(15, 20)), scheduled())
        shadowOf(alarmManager).scheduledAlarms.forEach { assertEquals(AlarmManager.RTC_WAKEUP, it.type) }
    }

    @Test
    fun 끼니를_끄면_그_끼니만_예약하지_않는다() {
        AppClock.now = { at(15, 12) }
        settings(MealReminderSettings(true, PreferenceManager.DEFAULT_MEAL_ALARMS + (LUNCH to MealAlarm(false, 13, 30))))
        MealReminder.sync(context)
        assertEquals(setOf(BREAKFAST, DINNER), scheduled().keys)

        // 다시 켜고 시각을 바꾸면 그 시각으로
        settings(MealReminderSettings(true, PreferenceManager.DEFAULT_MEAL_ALARMS + (LUNCH to MealAlarm(true, 12, 15))))
        MealReminder.sync(context)
        assertEquals(at(15, 12, 15), scheduled()[LUNCH])
        assertEquals(3, scheduled().size) // 다시 예약해도 끼니마다 하나
    }

    @Test
    fun 전체를_끄거나_로그아웃하면_모두_취소() {
        MealReminder.sync(context)
        assertEquals(3, scheduled().size)

        settings(MealReminderSettings(enabled = false))
        MealReminder.sync(context)
        assertTrue(scheduled().isEmpty())

        settings(MealReminderSettings(enabled = true))
        MealReminder.sync(context)
        PreferenceManager.clear(context) // 로그아웃
        MealReminder.sync(context)
        assertTrue(scheduled().isEmpty())
    }

    @Test
    fun 운동_알림과_따로_예약된다() {
        PreferenceManager.saveReminder(context, PreferenceManager.ReminderSettings(enabled = true, since = today))
        WorkoutReminder.sync(context)
        MealReminder.sync(context)
        assertEquals(4, shadowOf(alarmManager).scheduledAlarms.size)

        MealReminder.cancelAll(context)
        assertEquals(1, shadowOf(alarmManager).scheduledAlarms.size) // 운동 알림은 그대로
    }

    // ---------- 알림 조건 · 문구 ----------

    @Test
    fun 끼니가_비어있으면_알림() {
        assertEquals("점심 기록을 남겨 볼까요? 사진만 먼저 넣어 두어도 돼요", check(LUNCH))

        val n = posted().single()
        assertEquals("점심 드셨나요?", shadowOf(n).contentTitle.toString())
        assertEquals("점심 기록을 남겨 볼까요? 사진만 먼저 넣어 두어도 돼요", shadowOf(n).contentText.toString())
        assertEquals(MealReminder.CHANNEL_ID, n.channelId)
        assertEquals("식사 알림", notificationManager.getNotificationChannel(MealReminder.CHANNEL_ID).name)
        assertEquals(R.drawable.ic_notification_meal, n.smallIcon.resId)
    }

    @Test
    fun 음식_사진_안먹음_중_하나라도_있으면_알림없음() {
        eat(LUNCH)
        assertNull(check(LUNCH))

        // "안 먹음"
        runBlocking { repo.setSkipped(owner, today, DINNER, true) }
        assertNull(check(DINNER))

        // 사진만 있는 끼니 (음식은 나중에)
        runBlocking { db.mealDao().insertMeal(MealEntity(ownerId = owner, date = today, mealType = BREAKFAST, photoPath = "p.enc")) }
        assertNull(check(BREAKFAST))

        assertTrue(posted().isEmpty())
    }

    @Test
    fun 어제_기록이나_다른_끼니_기록은_상관없다() {
        eat(LUNCH, date = "2026-12-14")
        eat(BREAKFAST)
        assertTrue(check(LUNCH) != null)
    }

    @Test
    fun 다른_계정의_기록은_세지_않는다() {
        runBlocking { repo.addItem(OwnerId.of("other@example.com"), today, LUNCH, "김밥", 480) }
        assertTrue(check(LUNCH) != null)
    }

    @Test
    fun 끄거나_그_끼니를_껐거나_로그아웃했으면_알림없음() {
        settings(MealReminderSettings(true, PreferenceManager.DEFAULT_MEAL_ALARMS + (LUNCH to MealAlarm(false, 13, 30))))
        assertNull(check(LUNCH))

        settings(MealReminderSettings(enabled = false))
        assertNull(check(DINNER))

        settings(MealReminderSettings(enabled = true))
        PreferenceManager.clear(context)
        assertNull(check(LUNCH))

        assertNull(check(SNACK)) // 간식은 알림 없음
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 알림_권한이_없으면_띄우지_않는다() {
        shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        assertNull(check(LUNCH))
        assertTrue(posted().isEmpty())
    }

    @Test
    fun 새_끼니_알림은_앞_알림을_대신한다() {
        check(BREAKFAST)
        check(LUNCH)

        val n = posted().single()
        assertEquals("점심 드셨나요?", shadowOf(n).contentTitle.toString())
    }

    // ---------- 리시버 ----------

    @Test
    fun 알람이_울리면_확인해서_알림을_띄우고_다음날로_다시_예약() {
        receive(LUNCH)

        assertEquals(1, posted().size)
        assertEquals(at(16, 13, 30), scheduled()[LUNCH])
    }

    @Test
    fun 기록했으면_알람이_울려도_알림없이_다음날_예약만() {
        eat(LUNCH)
        receive(LUNCH)

        assertTrue(posted().isEmpty())
        assertEquals(at(16, 13, 30), scheduled()[LUNCH])
    }

    @Test
    fun 재부팅_앱업데이트_후에는_다시_예약만() {
        for (action in listOf(Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED)) {
            MealReminder.cancelAll(context)

            ReminderReceiver().onReceive(context, Intent(action))

            assertEquals(3, scheduled().size)
        }
        assertTrue(posted().isEmpty())
    }

    // ---------- 누르면 Diet · 기록하면 지우기 ----------

    @Test
    fun 알림을_누르면_로그인_화면을_거쳐_입력하기의_Diet_탭이_열린다() {
        check(LUNCH)
        val open = shadowOf(posted().single().contentIntent).savedIntent
        assertEquals(LoginActivity::class.java.name, open.component!!.className)

        // 로그인되어 있으면 Login → Main 으로 "Diet 열기"를 넘긴다
        val login = Robolectric.buildActivity(LoginActivity::class.java, open).setup().get()
        val main = shadowOf(login).nextStartedActivity
        assertEquals(MainActivity::class.java.name, main.component!!.className)
        assertTrue(main.getBooleanExtra(MainActivity.EXTRA_OPEN_DIET, false))

        val controller = Robolectric.buildActivity(MainActivity::class.java, main).setup()
        idle()
        val activity = controller.get()
        assertEquals(R.id.nav_input, activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
        val input = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment
        assertEquals(InputFragment.TAB_DIET, input.selectedTab)
        controller.pause().stop().destroy()
    }

    @Test
    fun 그냥_열면_프로필이_먼저() {
        val controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
        assertEquals(R.id.nav_profile, controller.get().findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
        controller.pause().stop().destroy()
    }

    @Test
    fun 알림이_뜬_끼니를_기록하면_알림이_지워진다() {
        check(LUNCH)
        val controller = Robolectric.buildActivity(MainActivity::class.java, Intent(context, MainActivity::class.java)
            .putExtra(MainActivity.EXTRA_OPEN_DIET, true)).setup()
        idle()
        assertEquals(1, notificationManager.activeNotifications.size)

        // 다른 끼니를 기록하면 그대로
        eat(BREAKFAST)
        idle()
        assertEquals(1, notificationManager.activeNotifications.size)

        eat(LUNCH)
        idle()
        assertEquals(0, notificationManager.activeNotifications.size)
        controller.pause().stop().destroy()
    }

    @Test
    fun 어제_같은_끼니를_기록해도_오늘_알림은_그대로() {
        check(LUNCH)
        MealReminder.clearIfRecorded(context, "2026-12-14", setOf(LUNCH))
        assertEquals(1, notificationManager.activeNotifications.size)
        MealReminder.clearIfRecorded(context, today, setOf(LUNCH))
        assertEquals(0, notificationManager.activeNotifications.size)
    }

    @Test
    fun 로그아웃하면_떠_있는_알림도_지운다() {
        check(LUNCH)
        MealReminder.cancelAll(context)
        assertEquals(0, notificationManager.activeNotifications.size)
    }
}
