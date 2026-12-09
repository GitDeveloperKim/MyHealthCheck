package com.example.myapplication01.widget

import android.Manifest
import android.app.AlarmManager
import android.app.Application
import android.app.NotificationManager
import android.appwidget.AppWidgetManager
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.WorkoutRecorder
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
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
import org.robolectric.shadows.ShadowDialog
import java.util.Calendar

/** 홈 화면 위젯: 운동 고르기 · 값 · 바로 입력 · 타이머(세트 · 휴식 알람) · 로그인 상태 · 목록 창 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class QuickLogWidgetTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var originalWidgetScope: CoroutineScope
    private lateinit var originalRecorderScope: CoroutineScope

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private var now = 0L
    private var widgetId = 0

    private val widgets get() = shadowOf(AppWidgetManager.getInstance(context))
    private val view: View get() = widgets.getViewFor(widgetId)
    private fun text(id: Int) = view.findViewById<TextView>(id).text.toString()
    private fun visible(id: Int) = view.findViewById<View>(id).visibility == View.VISIBLE

    private fun at(day: Int, hour: Int, minute: Int = 0) =
        Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, day, hour, minute) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        now = at(15, 19)
        AppClock.now = { now }
        originalWidgetScope = QuickLogWidget.scope
        QuickLogWidget.scope = CoroutineScope(Dispatchers.Unconfined)
        originalRecorderScope = WorkoutRecorder.scope
        WorkoutRecorder.scope = CoroutineScope(Dispatchers.Unconfined)
        shadowOf(context as Application).grantPermissions(Manifest.permission.POST_NOTIFICATIONS)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        QuickLogWidget.scope = originalWidgetScope
        WorkoutRecorder.scope = originalRecorderScope
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun addWidget() {
        widgetId = widgets.createWidget(QuickLogWidget::class.java, R.layout.widget_quick_log)
    }

    private fun press(action: String, phaseStartedAt: Long = 0L) =
        runBlocking { QuickLogWidget.handle(context, widgetId, action, phaseStartedAt) }

    private fun records(): List<WorkoutRecordEntity> = runBlocking { db.workoutRecordDao().getByDate(owner, "2026-12-15") }
    private fun exercises() = runBlocking { db.exerciseDao().getVisible(owner) }
    private val state get() = QuickLogStore.load(context, widgetId)

    private fun restAlarms() = shadowOf(context.getSystemService(AlarmManager::class.java)).scheduledAlarms
        .filter { shadowOf(it.operation).savedIntent.action == QuickLogWidget.ACTION_REST_DONE }

    private fun notifications() = shadowOf(context.getSystemService(NotificationManager::class.java)).allNotifications

    // ---------- 처음 · 로그인 ----------

    @Test
    fun 처음에는_목록의_첫_운동과_기본값을_보여준다() {
        addWidget()
        assertEquals("벤치프레스 · 가슴", text(R.id.widget_exercise_name))
        assertEquals("3세트", text(R.id.widget_sets_value))
        assertEquals("10회", text(R.id.widget_reps_value))
        assertEquals("맨몸", text(R.id.widget_weight_value))
        assertEquals("⏱ 시작", text(R.id.widget_timer_button))
        assertEquals("입력하기", text(R.id.widget_save))
        assertTrue(!visible(R.id.widget_chronometer))
        assertTrue(!visible(R.id.widget_cancel))
        assertTrue(!visible(R.id.widget_login_message))
    }

    @Test
    fun 로그인하지_않았으면_로그인_안내만_보여준다() {
        PreferenceManager.clear(context)
        addWidget()
        assertTrue(visible(R.id.widget_login_message))
        assertTrue(!visible(R.id.widget_content))
        press(QuickLogWidget.ACTION_SAVE)
        assertTrue(records().isEmpty())
    }

    @Test
    fun 로그아웃하면_타이머를_멈추고_다른_계정으로_로그인하면_처음부터() {
        addWidget()
        press(QuickLogWidget.ACTION_NEXT)
        press(QuickLogWidget.ACTION_TIMER)
        PreferenceManager.clear(context)
        runBlocking { QuickLogWidget.refresh(context, widgetId) }
        assertTrue(visible(R.id.widget_login_message))
        assertEquals(QuickLogState.Phase.IDLE, state.phase)

        PreferenceManager.saveUser(context, email = "other@example.com", name = "다른 사람", photoUrl = null)
        runBlocking { QuickLogWidget.refresh(context, widgetId) }
        assertEquals("벤치프레스 · 가슴", text(R.id.widget_exercise_name))
        assertEquals(OwnerId.of("other@example.com"), state.ownerId)
    }

    // ---------- 운동 고르기 · 값 ----------

    @Test
    fun 화살표로_운동을_넘기고_끝에서_처음으로_돌아간다() {
        addWidget()
        press(QuickLogWidget.ACTION_NEXT)
        assertEquals("스쿼트 · 다리", text(R.id.widget_exercise_name))
        press(QuickLogWidget.ACTION_PREV)
        press(QuickLogWidget.ACTION_PREV)
        assertEquals("줄넘기 · 유산소", text(R.id.widget_exercise_name))
    }

    @Test
    fun 유산소는_세트_대신_분을_보여준다() {
        addWidget()
        press(QuickLogWidget.ACTION_PREV) // 줄넘기
        assertTrue(!visible(R.id.widget_sets_group))
        assertTrue(!visible(R.id.widget_weight_group))
        assertTrue(visible(R.id.widget_minutes_group))
        assertEquals("30분", text(R.id.widget_minutes_value))
        press(QuickLogWidget.ACTION_MINUTES_MINUS)
        assertEquals("25분", text(R.id.widget_minutes_value))
    }

    @Test
    fun 운동을_고르면_그_운동의_마지막_기록으로_채운다() {
        val squat = exercises().first { it.name == "스쿼트" }
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = owner, exerciseId = squat.id, exerciseName = "스쿼트", category = ExerciseCategory.LEG,
                    date = "2026-12-10", startedAt = at(10, 19), finishedAt = at(10, 19, 20),
                    sets = 5, reps = 8, exerciseMs = 300_000, restMs = 240_000, weightKg = 80.0,
                )
            )
        }
        addWidget()
        press(QuickLogWidget.ACTION_NEXT)
        assertEquals("5세트", text(R.id.widget_sets_value))
        assertEquals("8회", text(R.id.widget_reps_value))
        assertEquals("80kg", text(R.id.widget_weight_value))
    }

    @Test
    fun 버튼으로_세트_횟수_무게를_바꾼다() {
        addWidget()
        press(QuickLogWidget.ACTION_SETS_PLUS)
        press(QuickLogWidget.ACTION_REPS_MINUS)
        press(QuickLogWidget.ACTION_WEIGHT_PLUS)
        press(QuickLogWidget.ACTION_WEIGHT_PLUS)
        assertEquals("4세트", text(R.id.widget_sets_value))
        assertEquals("9회", text(R.id.widget_reps_value))
        assertEquals("5kg", text(R.id.widget_weight_value))
    }

    @Test
    fun 위젯_버튼을_누르면_위젯으로_전달된다() {
        addWidget()
        view.findViewById<View>(R.id.widget_sets_plus).performClick()
        shadowOf(Looper.getMainLooper()).idle()
        // Robolectric 은 보낸 방송을 기록만 하므로, 기록된 방송을 위젯에 직접 넘긴다
        val sent = shadowOf(context as Application).broadcastIntents.last()
        assertEquals(QuickLogWidget.ACTION_SETS_PLUS, sent.action)
        assertEquals(widgetId, sent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, -1))
        QuickLogWidget().onReceive(context, sent)
        assertEquals("4세트", text(R.id.widget_sets_value))
    }

    @Test
    fun 고른_운동이_지워지면_첫_운동으로_돌아간다() {
        addWidget()
        press(QuickLogWidget.ACTION_NEXT) // 스쿼트
        runBlocking { db.exerciseDao().markDeleted(state.exerciseId!!) }
        QuickLogWidget.refreshAll(context)
        assertEquals("벤치프레스 · 가슴", text(R.id.widget_exercise_name))
    }

    @Test
    fun 내가_추가한_운동도_고를_수_있다() {
        runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "케이블 크로스", category = ExerciseCategory.CHEST)) }
        addWidget()
        press(QuickLogWidget.ACTION_PREV)
        assertEquals("케이블 크로스 · 가슴", text(R.id.widget_exercise_name))
    }

    // ---------- 입력하기 ----------

    @Test
    fun 바로_입력하면_정한_값과_추정_시간으로_기록한다() {
        addWidget()
        press(QuickLogWidget.ACTION_WEIGHT_PLUS)
        press(QuickLogWidget.ACTION_SAVE)
        val r = records().single()
        assertEquals("벤치프레스", r.exerciseName)
        assertEquals(ExerciseCategory.CHEST, r.category)
        assertEquals(3, r.sets)
        assertEquals(10, r.reps)
        assertEquals(2.5, r.weightKg!!, 0.0)
        assertEquals(180_000L, r.exerciseMs)
        assertEquals(120_000L, r.restMs)
        assertEquals(now, r.finishedAt)
        assertEquals("✓ 기록했어요\n벤치프레스 3세트 × 10회 · 2.5kg", text(R.id.widget_status))
    }

    @Test
    fun 같은_운동을_다시_입력하면_따로_기록한다() {
        addWidget()
        press(QuickLogWidget.ACTION_SAVE)
        now += 600_000
        press(QuickLogWidget.ACTION_SAVE)
        assertEquals(2, records().size)
    }

    @Test
    fun 값을_바꾸면_기록했어요_표시가_사라진다() {
        addWidget()
        press(QuickLogWidget.ACTION_SAVE)
        press(QuickLogWidget.ACTION_REPS_PLUS)
        assertEquals("⏱ 로 시간을 재거나, 바로 입력해도 돼요", text(R.id.widget_status))
    }

    // ---------- 타이머 ----------

    @Test
    fun 타이머로_세트와_휴식을_재고_입력하기로_저장한다() {
        addWidget()
        press(QuickLogWidget.ACTION_SETS_MINUS) // 2세트
        val start = now
        press(QuickLogWidget.ACTION_TIMER)
        assertEquals("1/2세트 운동 중", text(R.id.widget_status))
        assertEquals("세트 끝", text(R.id.widget_timer_button))
        assertTrue(visible(R.id.widget_chronometer))
        assertTrue(visible(R.id.widget_cancel))
        assertTrue(view.findViewById<View>(R.id.widget_prev).visibility != View.VISIBLE)

        now += 40_000
        press(QuickLogWidget.ACTION_TIMER) // 1세트 끝 → 휴식
        assertEquals("휴식 · 다음 2/2세트", text(R.id.widget_status))
        assertEquals("다음 세트", text(R.id.widget_timer_button))
        val alarm = restAlarms().single()
        assertEquals(now + QuickLogWidget.restMs, alarm.triggerAtTime)

        // 휴식 끝 알람 → 진동 · 알림, 다음 세트 대기
        now += QuickLogWidget.restMs
        press(QuickLogWidget.ACTION_REST_DONE, shadowOf(alarm.operation).savedIntent.getLongExtra("phase_started_at", 0))
        assertEquals("휴식 끝 · 2/2세트 시작해요", text(R.id.widget_status))
        assertEquals("휴식 끝!", shadowOf(notifications().single()).contentTitle)
        assertTrue(restAlarms().isEmpty())

        now += 30_000
        press(QuickLogWidget.ACTION_TIMER) // 2세트 시작 (알림 지움)
        assertTrue(notifications().isEmpty())
        now += 50_000
        press(QuickLogWidget.ACTION_TIMER) // 2세트 끝 → 저장하지 않고 [입력하기] 를 기다림
        val finishedAt = now
        assertTrue(records().isEmpty())
        assertEquals("모든 세트 끝 · 입력하기를 눌러 기록하세요", text(R.id.widget_status))
        assertTrue(!visible(R.id.widget_timer_button))
        assertTrue(visible(R.id.widget_save))
        assertTrue(visible(R.id.widget_cancel))

        // 실제로는 8회만 했으면 고치고 입력
        press(QuickLogWidget.ACTION_REPS_MINUS)
        press(QuickLogWidget.ACTION_REPS_MINUS)
        now += 20_000
        press(QuickLogWidget.ACTION_SAVE)

        val r = records().single()
        assertEquals(2, r.sets)
        assertEquals(8, r.reps)
        assertEquals(90_000L, r.exerciseMs)
        assertEquals(QuickLogWidget.restMs, r.restMs)
        assertEquals(start, r.startedAt)
        assertEquals(finishedAt, r.finishedAt) // 끝난 시각은 마지막 [세트 끝]
        assertEquals(QuickLogState.Phase.IDLE, state.phase)
        assertEquals("✓ 기록했어요\n벤치프레스 2세트 × 8회", text(R.id.widget_status))
    }

    @Test
    fun 모든_세트를_끝낸_뒤_세트를_늘리면_한_세트_더_할_수_있다() {
        addWidget()
        press(QuickLogWidget.ACTION_SETS_MINUS)
        press(QuickLogWidget.ACTION_SETS_MINUS) // 1세트
        press(QuickLogWidget.ACTION_TIMER)
        now += 30_000
        press(QuickLogWidget.ACTION_TIMER) // 모든 세트 끝
        press(QuickLogWidget.ACTION_SETS_PLUS) // 2세트로
        assertEquals("휴식 끝 · 2/2세트 시작해요", text(R.id.widget_status))
        assertEquals("다음 세트", text(R.id.widget_timer_button))
        press(QuickLogWidget.ACTION_TIMER)
        now += 30_000
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_SAVE)
        assertEquals(2, records().single().sets)
    }

    @Test
    fun 모든_세트를_끝내고_취소하면_기록하지_않는다() {
        addWidget()
        press(QuickLogWidget.ACTION_SETS_MINUS)
        press(QuickLogWidget.ACTION_SETS_MINUS)
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_CANCEL)
        assertTrue(records().isEmpty())
        assertEquals("⏱ 시작", text(R.id.widget_timer_button))
    }

    @Test
    fun 휴식을_일찍_끝내면_늦게_온_알람은_무시한다() {
        addWidget()
        press(QuickLogWidget.ACTION_TIMER)
        now += 30_000
        press(QuickLogWidget.ACTION_TIMER)
        val stale = shadowOf(restAlarms().single().operation).savedIntent.getLongExtra("phase_started_at", 0)
        now += 10_000
        press(QuickLogWidget.ACTION_TIMER) // 다음 세트
        assertTrue(restAlarms().isEmpty())
        now += QuickLogWidget.restMs
        press(QuickLogWidget.ACTION_REST_DONE, stale)
        assertTrue(notifications().isEmpty())
        assertEquals(QuickLogState.Phase.EXERCISING, state.phase)
    }

    @Test
    fun 휴식_알람이_오지_않아도_시간이_지났으면_다음_세트_대기로_보여준다() {
        addWidget()
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_TIMER)
        now += QuickLogWidget.restMs + 5_000
        runBlocking { QuickLogWidget.refresh(context, widgetId) }
        assertEquals(QuickLogState.Phase.READY, state.phase)
        assertEquals(QuickLogWidget.restMs, state.restMs)
    }

    @Test
    fun 타이머_도중에_입력하면_그때까지_한_세트로_저장한다() {
        addWidget()
        press(QuickLogWidget.ACTION_TIMER)
        now += 45_000
        press(QuickLogWidget.ACTION_SAVE)
        val r = records().single()
        assertEquals(1, r.sets)
        assertEquals(45_000L, r.exerciseMs)
    }

    @Test
    fun 취소하면_기록하지_않고_처음으로() {
        addWidget()
        press(QuickLogWidget.ACTION_TIMER)
        now += 45_000
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_CANCEL)
        assertTrue(records().isEmpty())
        assertTrue(restAlarms().isEmpty())
        assertEquals("⏱ 시작", text(R.id.widget_timer_button))
    }

    @Test
    fun 타이머_중에는_운동을_바꿀_수_없다() {
        addWidget()
        press(QuickLogWidget.ACTION_TIMER)
        press(QuickLogWidget.ACTION_NEXT)
        assertEquals("벤치프레스 · 가슴", text(R.id.widget_exercise_name))
        assertTrue(!QuickLogWidget.canChooseExercise(context, widgetId))
    }

    @Test
    fun 유산소_타이머는_운동_끝_뒤_입력하기로_실제_분을_저장한다() {
        addWidget()
        press(QuickLogWidget.ACTION_PREV) // 줄넘기
        press(QuickLogWidget.ACTION_TIMER)
        assertEquals("운동 중", text(R.id.widget_status))
        assertEquals("운동 끝", text(R.id.widget_timer_button))
        now += 12 * 60_000L
        press(QuickLogWidget.ACTION_TIMER)
        assertTrue(records().isEmpty())
        assertEquals("운동 끝 · 입력하기를 눌러 기록하세요", text(R.id.widget_status))
        press(QuickLogWidget.ACTION_SAVE)
        val r = records().single()
        assertEquals("줄넘기", r.exerciseName)
        assertEquals(12 * 60_000L, r.exerciseMs)
        assertEquals(11.0, r.met!!, 0.0)
        assertEquals("✓ 기록했어요\n줄넘기 12분", text(R.id.widget_status))
    }

    @Test
    fun 위젯을_지우면_저장한_상태도_지운다() {
        addWidget()
        press(QuickLogWidget.ACTION_SETS_PLUS)
        QuickLogWidget().onDeleted(context, intArrayOf(widgetId))
        assertNull(QuickLogStore.load(context, widgetId).exerciseId)
    }

    // ---------- 목록 창 ----------

    @Test
    fun 이름을_누르면_운동_목록에서_고를_수_있다() {
        addWidget()
        val activity = Robolectric.buildActivity(
            QuickLogPickerActivity::class.java,
            QuickLogPickerActivity.intent(context, widgetId, QuickLogPickerActivity.MODE_EXERCISE),
        ).setup().get()
        shadowOf(Looper.getMainLooper()).idle()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        val list = dialog.listView
        assertEquals("벤치프레스 · 가슴", list.adapter.getItem(0).toString())
        list.performItemClick(list.adapter.getView(2, null, list), 2, list.adapter.getItemId(2))
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("데드리프트 · 등", text(R.id.widget_exercise_name))
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 무게를_눌러_직접_넣고_비우면_맨몸() {
        addWidget()
        fun enter(value: String) {
            Robolectric.buildActivity(
                QuickLogPickerActivity::class.java,
                QuickLogPickerActivity.intent(context, widgetId, QuickLogPickerActivity.MODE_WEIGHT),
            ).setup()
            val dialog = ShadowDialog.getLatestDialog() as AlertDialog
            val input = dialog.findViewById<android.widget.EditText>(android.R.id.edit)
                ?: (dialog.findViewById<android.widget.FrameLayout>(androidx.appcompat.R.id.custom)!!.getChildAt(0) as android.view.ViewGroup).getChildAt(0) as android.widget.EditText
            input.setText(value)
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
            shadowOf(Looper.getMainLooper()).idle()
        }
        enter("62.5")
        assertEquals("62.5kg", text(R.id.widget_weight_value))
        enter("")
        assertEquals("맨몸", text(R.id.widget_weight_value))
        enter("abc") // 잘못된 값 → 그대로
        assertEquals("맨몸", text(R.id.widget_weight_value))
    }

    // ---------- 영어 ----------

    @Test
    @Config(qualifiers = "en")
    fun 영어_기기에서는_영어로_보인다() {
        addWidget()
        assertEquals("Bench press · Chest", text(R.id.widget_exercise_name)) // 기본 운동 이름도 영어 (기록에는 한국어로 남는다)
        assertEquals("3 sets", text(R.id.widget_sets_value))
        assertEquals("10 reps", text(R.id.widget_reps_value))
        assertEquals("BW", text(R.id.widget_weight_value))
        assertEquals("Log", text(R.id.widget_save))
        press(QuickLogWidget.ACTION_SAVE)
        assertEquals("✓ Logged\nBench press 3 × 10", text(R.id.widget_status))
        // 기록에는 한국어 이름 (언어를 바꿔도 같은 운동으로 묶인다)
        assertEquals("벤치프레스", records().single().exerciseName)
    }
}
