package com.example.myapplication01.ui.activity

import android.content.Intent
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.WorkoutRecorder
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.view.ProgressClockView
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/**
 * TimerActivity 의 운동/휴식 카운트다운 흐름 테스트.
 * README.md 의 "운동 타이머 흐름" 시나리오를 그대로 따라간다.
 * 카운트다운은 메인 Looper 시간을 직접 흘려서(idleFor) 확인한다.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TimerActivityTest {

    private lateinit var controller: ActivityController<TimerActivity>
    private val activity get() = controller.get()

    private val clock get() = activity.findViewById<ProgressClockView>(R.id.alarm_clock)
    private val startButton get() = activity.findViewById<Button>(R.id.startButton)
    private val stopButton get() = activity.findViewById<Button>(R.id.stopButton)
    private val resetButton get() = activity.findViewById<Button>(R.id.resetButton)
    private val setDoneButton get() = activity.findViewById<Button>(R.id.setDoneButton)
    private val restSkipButton get() = activity.findViewById<Button>(R.id.restSkipButton)
    private val backButton get() = activity.findViewById<View>(R.id.backButton)
    private val restPanel get() = activity.findViewById<View>(R.id.restPanel)
    private val setProgress get() = activity.findViewById<TextView>(R.id.setProgress)
    private val setStatus get() = activity.findViewById<TextView>(R.id.setStatus)
    private val exerciseMin get() = activity.findViewById<EditText>(R.id.exerciseMinInput)
    private val exerciseSec get() = activity.findViewById<EditText>(R.id.exerciseSecInput)
    private val restMin get() = activity.findViewById<EditText>(R.id.restMinInput)
    private val restSec get() = activity.findViewById<EditText>(R.id.restSecInput)

    private val green get() = ContextCompat.getColor(activity, R.color.exercise_clock_fill)
    private val red get() = ContextCompat.getColor(activity, R.color.rest_clock_fill)

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalScope: CoroutineScope
    private val email = "tester@example.com"
    private var benchId = 0L

    @Before
    fun setUp() {
        // 암호화 없는 메모리 DB + 바로 실행되는 저장 → [운동 완료] 직후 기록을 바로 확인할 수 있다
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalScope = WorkoutRecorder.scope
        WorkoutRecorder.scope = CoroutineScope(Dispatchers.Unconfined)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        benchId = runBlocking { db.exerciseDao().observeVisible(null).first() }.first { it.name == "벤치프레스" }.id
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
        WorkoutRecorder.scope = originalScope
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    // ---------- 도우미 ----------

    private fun launchExercise(
        sets: Int = 3,
        reps: Int = 10,
        name: String = "스쿼트",
        exerciseId: Long? = null,
        category: ExerciseCategory? = ExerciseCategory.LEG,
    ) {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.newIntent(context, name, sets, reps, exerciseId, category),
        ).setup()
    }

    /** 기록된 시간 비교. 테스트 시계가 버튼 처리 중 1ms 정도 흐를 수 있어 10ms 까지는 같다고 본다 */
    private fun assertMs(expected: Long, actual: Long) {
        assertTrue("expected ${expected}ms but was ${actual}ms", kotlin.math.abs(expected - actual) <= 10L)
    }

    /** 이 사용자의 모든 운동 기록 */
    private fun savedRecords(): List<WorkoutRecordEntity> {
        val dates = db.query("SELECT DISTINCT date FROM workout_record ORDER BY date", null).use { c ->
            buildList { while (c.moveToNext()) add(c.getString(0)) }
        }
        return runBlocking { dates.flatMap { db.workoutRecordDao().getByDate(OwnerId.of(email), it) } }
    }

    /** 운동 목록을 거치지 않고 연 일반 타이머 */
    private fun launchPlain() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            Intent(context, TimerActivity::class.java),
        ).setup()
    }

    /** 메인 Looper 의 시계를 ms 만큼 흘린다 (CountDownTimer 진행) */
    private fun advance(ms: Long) {
        shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))
    }

    private fun str(resId: Int, vararg args: Any) = activity.getString(resId, *args)

    private fun latestToast(): String? = ShadowToast.getTextOfLatestToast()?.toString()

    /** 기본 2분 운동을 끝까지 진행 */
    private fun finishExercise() {
        startButton.performClick()
        advance(2 * 60_000L + 500L)
    }

    // ---------- 초기 상태 ----------

    @Test
    fun 처음_열면_기본_운동2분_휴식1분이_입력되어_있다() {
        launchExercise()

        assertEquals("2", exerciseMin.text.toString())
        assertEquals("00", exerciseSec.text.toString())
        assertEquals("1", restMin.text.toString())
        assertEquals("00", restSec.text.toString())
    }

    @Test
    fun 처음_열면_시계에_운동시간이_표시되고_색은_칠해지지_않는다() {
        launchExercise()

        assertEquals("02:00", clock.timeText)
        assertEquals(0f, clock.progress)
    }

    @Test
    fun 처음_열면_Start만_누를수_있다() {
        launchExercise()

        assertTrue(startButton.isEnabled)
        assertFalse(stopButton.isEnabled)
        assertFalse(resetButton.isEnabled)
        assertFalse(setDoneButton.isEnabled)
        assertEquals(View.VISIBLE, setDoneButton.visibility)
        assertEquals(str(R.string.timer_set_progress, 1, 3), setProgress.text.toString())
        assertEquals(str(R.string.timer_press_start, 1), setStatus.text.toString())
    }

    @Test
    fun 세트_시작전에_운동시간을_고치면_시계_숫자가_바로_바뀐다() {
        launchExercise()

        exerciseMin.setText("1")
        exerciseSec.setText("30")

        assertEquals("01:30", clock.timeText)
    }

    @Test
    fun 운동시간_입력이_잘못되면_시계_숫자를_숨긴다() {
        launchExercise()

        exerciseMin.setText("0")
        exerciseSec.setText("0")

        assertNull(clock.timeText)
    }

    // ---------- 운동 카운트다운 ----------

    @Test
    fun Start를_누르면_시계가_녹색으로_채워지고_남은시간이_줄어든다() {
        launchExercise()

        startButton.performClick()
        advance(60_500L)

        assertEquals(green, clock.fillColor)
        assertEquals(0.5f, clock.progress, 0.01f)
        assertEquals("01:00", clock.timeText)
    }

    @Test
    fun 운동중에는_Stop만_누를수_있고_시간설정칸은_잠긴다() {
        launchExercise()

        startButton.performClick()

        assertFalse(startButton.isEnabled)
        assertTrue(stopButton.isEnabled)
        assertTrue(resetButton.isEnabled)
        assertFalse(setDoneButton.isEnabled)
        listOf(exerciseMin, exerciseSec, restMin, restSec).forEach { assertFalse(it.isEnabled) }
        assertEquals(str(R.string.timer_set_status, 10), setStatus.text.toString())
    }

    @Test
    fun 운동시간이_끝나면_알림메시지와_함께_세트완료를_누를수_있다() {
        launchExercise()

        finishExercise()

        assertEquals(str(R.string.timer_exercise_over, 1), latestToast())
        assertEquals(1f, clock.progress)
        assertEquals("00:00", clock.timeText)
        assertTrue(setDoneButton.isEnabled)
        assertFalse(startButton.isEnabled)
        assertFalse(stopButton.isEnabled)
        assertEquals(str(R.string.timer_exercise_finished_status), setStatus.text.toString())
    }

    @Test
    fun 운동시간이_끝나면_진동이_울린다() {
        launchExercise()

        finishExercise()

        val vibrator = activity.getSystemService(android.os.Vibrator::class.java)
        assertTrue(shadowOf(vibrator).pattern.contentEquals(longArrayOf(0, 300, 150, 300)))
    }

    @Test
    fun 설정한_운동시간만큼만_진행된다() {
        launchExercise()
        exerciseMin.setText("0")
        exerciseSec.setText("10")

        startButton.performClick()
        advance(9_000L)
        assertFalse(setDoneButton.isEnabled)

        advance(1_500L)
        assertTrue(setDoneButton.isEnabled)
        assertEquals(str(R.string.timer_exercise_over, 1), latestToast())
    }

    @Test
    fun 잘못된_운동시간이면_오류메시지를_띄우고_시작하지_않는다() {
        launchExercise()
        exerciseMin.setText("1")
        exerciseSec.setText("75")

        startButton.performClick()

        assertEquals(str(R.string.timer_duration_error, str(R.string.timer_exercise_label)), latestToast())
        assertTrue(startButton.isEnabled)
        assertFalse(stopButton.isEnabled)
        assertEquals(0f, clock.progress)
    }

    // ---------- Stop / 이어서 하기 ----------

    @Test
    fun Stop하면_카운트다운이_멈추고_세트완료를_누를수_있다() {
        launchExercise()
        startButton.performClick()
        advance(30_500L)

        stopButton.performClick()
        val progressAtStop = clock.progress
        advance(30_000L)

        assertEquals(progressAtStop, clock.progress)
        assertEquals("01:30", clock.timeText)
        assertTrue(setDoneButton.isEnabled)
        assertTrue(startButton.isEnabled)
        assertEquals(str(R.string.timer_stopped_status), setStatus.text.toString())
    }

    @Test
    fun Stop후_Start하면_멈춘지점부터_이어서_진행된다() {
        launchExercise()
        startButton.performClick()
        advance(30_500L)
        stopButton.performClick()
        advance(10_000L)

        startButton.performClick()
        advance(30_000L)

        assertEquals("01:00", clock.timeText)
        assertEquals(0.5f, clock.progress, 0.01f)
    }

    // ---------- 세트 완료 / 휴식 ----------

    @Test
    fun 세트완료를_누르면_시계가_빨간색으로_바뀌며_휴식이_시작된다() {
        launchExercise()
        finishExercise()

        setDoneButton.performClick()

        assertEquals(str(R.string.timer_set_done_toast, 1), latestToast())
        assertEquals(red, clock.fillColor)
        assertEquals(0f, clock.progress, 0.01f)
        assertEquals("01:00", clock.timeText)
        assertEquals(View.VISIBLE, restPanel.visibility)
        assertFalse(setDoneButton.isEnabled)
        assertFalse(stopButton.isEnabled)
        assertTrue(startButton.isEnabled)
        assertEquals(str(R.string.timer_rest_status, 2), setStatus.text.toString())
        assertEquals(str(R.string.timer_set_progress, 2, 3), setProgress.text.toString())
    }

    @Test
    fun 휴식중에는_시계가_빨간색으로_채워진다() {
        launchExercise()
        finishExercise()
        setDoneButton.performClick()

        advance(30_500L)

        assertEquals(red, clock.fillColor)
        assertEquals(0.5f, clock.progress, 0.01f)
        assertEquals("00:30", clock.timeText)
    }

    @Test
    fun 휴식이_끝나면_알림메시지후_다음세트_시작전_상태가_된다() {
        launchExercise()
        finishExercise()
        setDoneButton.performClick()

        advance(60_500L)

        assertEquals(str(R.string.timer_rest_over, 2), latestToast())
        assertEquals(0f, clock.progress)
        assertEquals("02:00", clock.timeText)
        assertEquals(View.INVISIBLE, restPanel.visibility)
        assertTrue(startButton.isEnabled)
        assertFalse(setDoneButton.isEnabled)
        listOf(exerciseMin, exerciseSec, restMin, restSec).forEach { assertTrue(it.isEnabled) }
        assertEquals(str(R.string.timer_press_start, 2), setStatus.text.toString())
    }

    @Test
    fun 설정한_휴식시간이_적용된다() {
        launchExercise()
        restMin.setText("0")
        restSec.setText("45")
        finishExercise()

        setDoneButton.performClick()

        assertEquals("00:45", clock.timeText)
        advance(45_500L)
        assertEquals(str(R.string.timer_rest_over, 2), latestToast())
    }

    @Test
    fun 운동시간보다_일찍_Stop하고_세트완료하면_바로_휴식이_시작된다() {
        launchExercise()
        startButton.performClick()
        advance(20_000L)
        stopButton.performClick()

        setDoneButton.performClick()

        assertEquals(red, clock.fillColor)
        assertEquals(View.VISIBLE, restPanel.visibility)
        assertEquals(str(R.string.timer_set_progress, 2, 3), setProgress.text.toString())
    }

    @Test
    fun 건너뛰기를_누르면_알림없이_휴식이_끝난다() {
        launchExercise()
        finishExercise()
        setDoneButton.performClick()
        ShadowToast.reset()

        restSkipButton.performClick()

        assertNull(latestToast())
        assertEquals(View.INVISIBLE, restPanel.visibility)
        assertEquals("02:00", clock.timeText)
        assertEquals(str(R.string.timer_press_start, 2), setStatus.text.toString())
    }

    @Test
    fun 휴식중_Start를_누르면_휴식을_끝내고_바로_다음세트를_시작한다() {
        launchExercise()
        finishExercise()
        setDoneButton.performClick()
        advance(10_000L)

        startButton.performClick()

        assertEquals(green, clock.fillColor)
        assertEquals(View.INVISIBLE, restPanel.visibility)
        assertTrue(stopButton.isEnabled)
        assertEquals(str(R.string.timer_set_status, 10), setStatus.text.toString())

        // 끝난 휴식 카운트다운이 뒤늦게 알림을 보내지 않는다
        ShadowToast.reset()
        advance(55_000L)
        assertNull(latestToast())
    }

    // ---------- 운동 완료 / 뒤로가기 ----------

    @Test
    fun 마지막세트에서는_버튼이름이_운동완료로_바뀐다() {
        launchExercise(sets = 1)

        assertEquals(str(R.string.timer_set_last_done), setDoneButton.text.toString())
    }

    @Test
    fun 운동완료를_누르면_완료메시지후_운동목록으로_돌아간다() {
        launchExercise(sets = 1)
        finishExercise()

        setDoneButton.performClick()

        assertEquals(str(R.string.timer_all_done, 1, "02:00"), latestToast())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 총운동시간은_실제로_운동한_시간만_더한다() {
        launchExercise(sets = 2)
        // 1세트: 30초만 하고 일찍 완료
        startButton.performClick()
        advance(30_000L)
        stopButton.performClick()
        setDoneButton.performClick()
        restSkipButton.performClick()
        // 2세트: 2분 다 채움
        finishExercise()

        setDoneButton.performClick()

        assertEquals(str(R.string.timer_all_done, 2, "02:30"), latestToast())
    }

    @Test
    fun 왼쪽위_뒤로가기를_누르면_바로_이전화면으로_돌아간다() {
        launchExercise()
        startButton.performClick()

        backButton.performClick()

        assertTrue(activity.isFinishing)
    }

    @Test
    fun 기기_뒤로가기는_한번만_누르면_종료되지_않는다() {
        launchExercise()

        activity.onKeyDown(android.view.KeyEvent.KEYCODE_BACK, null)

        assertFalse(activity.isFinishing)
        assertEquals("종료하려면 한 번 더 누르세요!!", latestToast())
    }

    // ---------- Reset ----------

    @Test
    fun Reset하면_처음상태로_돌아가고_시간설정은_유지된다() {
        launchExercise()
        exerciseMin.setText("1")
        exerciseSec.setText("00")
        startButton.performClick()
        advance(60_500L)
        setDoneButton.performClick()

        resetButton.performClick()

        assertEquals(str(R.string.timer_set_progress, 1, 3), setProgress.text.toString())
        assertEquals(str(R.string.timer_press_start, 1), setStatus.text.toString())
        assertEquals("01:00", clock.timeText)
        assertEquals(0f, clock.progress)
        assertEquals(View.INVISIBLE, restPanel.visibility)
        assertTrue(startButton.isEnabled)
        assertFalse(resetButton.isEnabled)
        assertEquals("1", exerciseMin.text.toString())

        // 취소된 휴식이 뒤늦게 알림을 보내지 않는다
        ShadowToast.reset()
        advance(70_000L)
        assertNull(latestToast())
    }

    // ---------- 시계 크기 고정 ----------

    @Test
    fun 휴식버튼_자리는_숨길때도_유지되어_시계크기가_바뀌지_않는다() {
        launchExercise()
        assertEquals(View.INVISIBLE, restPanel.visibility)

        startButton.performClick()
        assertEquals(View.INVISIBLE, restPanel.visibility)
    }

    @Test
    fun 안내문구는_항상_2줄_높이를_차지한다() {
        launchExercise()

        assertEquals(2, setStatus.minLines)
        assertEquals(2, setStatus.maxLines)
    }

    // ---------- 운동 정보 없이 연 일반 타이머 ----------

    @Test
    fun 일반타이머는_세트표시와_세트완료_휴식영역이_없다() {
        launchPlain()

        assertEquals(View.GONE, setDoneButton.visibility)
        assertEquals(View.GONE, setProgress.visibility)
        assertEquals(View.GONE, restPanel.visibility)
    }

    @Test
    fun 일반타이머는_운동시간이_끝나면_알림후_바로_다시_시작할수_있다() {
        launchPlain()

        startButton.performClick()
        advance(2 * 60_000L + 500L)

        assertEquals(str(R.string.timer_exercise_over_simple), latestToast())
        assertTrue(startButton.isEnabled)
        assertEquals(0f, clock.progress)
        assertEquals("02:00", clock.timeText)
    }

    // ---------- 운동 완료 기록 저장 ----------

    @Test
    fun 운동완료를_누르면_운동기록이_저장된다() {
        launchExercise(sets = 2, reps = 12, name = "벤치프레스", exerciseId = benchId, category = ExerciseCategory.CHEST)
        finishExercise()
        setDoneButton.performClick()
        advance(60_500L) // 휴식 1분을 끝까지
        finishExercise()

        setDoneButton.performClick()

        val record = savedRecords().single()
        assertEquals(OwnerId.of(email), record.ownerId)
        assertEquals(benchId, record.exerciseId)
        assertEquals("벤치프레스", record.exerciseName)
        assertEquals(ExerciseCategory.CHEST, record.category)
        assertEquals(2, record.sets)
        assertEquals(12, record.reps)
        assertMs(4 * 60_000L, record.exerciseMs)
        assertMs(60_000L, record.restMs)
        assertEquals(RecordDates.of(record.startedAt), record.date)
        assertTrue(record.finishedAt >= record.startedAt)
    }

    @Test
    fun 휴식을_건너뛰면_실제로_쉰_시간만_기록된다() {
        launchExercise(sets = 2)
        finishExercise()
        setDoneButton.performClick()
        advance(20_000L)
        restSkipButton.performClick()
        finishExercise()

        setDoneButton.performClick()

        assertMs(20_000L, savedRecords().single().restMs)
    }

    @Test
    fun 휴식중_Start로_다음세트를_시작하면_그때까지_쉰_시간만_기록된다() {
        launchExercise(sets = 2)
        finishExercise()
        setDoneButton.performClick()
        advance(15_000L)
        startButton.performClick() // 휴식을 끝내고 2세트 시작
        advance(2 * 60_000L + 500L)

        setDoneButton.performClick()

        assertMs(15_000L, savedRecords().single().restMs)
    }

    @Test
    fun 휴식이_여러번이면_모두_더해서_기록된다() {
        launchExercise(sets = 3)
        finishExercise()
        setDoneButton.performClick()
        advance(10_000L)
        restSkipButton.performClick()
        finishExercise()
        setDoneButton.performClick()
        advance(60_500L) // 두 번째 휴식은 끝까지
        finishExercise()

        setDoneButton.performClick()

        val record = savedRecords().single()
        assertMs(70_000L, record.restMs)
        assertMs(6 * 60_000L, record.exerciseMs)
    }

    @Test
    fun 일찍_끝낸_세트는_실제_운동시간만_기록된다() {
        launchExercise(sets = 1)
        startButton.performClick()
        advance(45_000L)
        stopButton.performClick()

        setDoneButton.performClick()

        val record = savedRecords().single()
        assertMs(45_000L, record.exerciseMs)
        assertMs(0L, record.restMs)
    }

    @Test
    fun 운동완료_전에_나가면_기록하지_않는다() {
        launchExercise(sets = 2)
        finishExercise()
        setDoneButton.performClick()

        backButton.performClick()

        assertTrue(savedRecords().isEmpty())
    }

    @Test
    fun Reset하면_그전_운동과_휴식은_기록에_들어가지_않는다() {
        launchExercise(sets = 1)
        startButton.performClick()
        advance(30_000L)
        resetButton.performClick()

        finishExercise()
        setDoneButton.performClick()

        val record = savedRecords().single()
        assertMs(2 * 60_000L, record.exerciseMs)
        assertMs(0L, record.restMs)
    }

    @Test
    fun 운동부위를_모르면_기록하지_않는다() {
        launchExercise(sets = 1, category = null)
        finishExercise()

        setDoneButton.performClick()

        assertTrue(savedRecords().isEmpty())
        assertTrue(activity.isFinishing) // 기록과 상관없이 목록으로는 돌아간다
    }

    @Test
    fun 로그인정보가_없으면_기록하지_않는다() {
        PreferenceManager.clear(context)
        launchExercise(sets = 1)
        finishExercise()

        setDoneButton.performClick()

        assertTrue(savedRecords().isEmpty())
    }
}
