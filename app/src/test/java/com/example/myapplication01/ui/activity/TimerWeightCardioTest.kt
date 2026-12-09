package com.example.myapplication01.ui.activity

import kotlinx.coroutines.flow.first
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.WorkoutRecorder
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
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
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/** 타이머: 무게를 넣은 근력 운동 · 유산소(분, 휴식 없음) — DB 버전 7 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TimerWeightCardioTest {

    private val context get() = ApplicationProvider.getApplicationContext<android.content.Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalScope: CoroutineScope
    private lateinit var controller: ActivityController<TimerActivity>
    private val activity get() = controller.get()
    private val email = "tester@example.com"

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalScope = WorkoutRecorder.scope
        WorkoutRecorder.scope = CoroutineScope(Dispatchers.Unconfined)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        if (::controller.isInitialized) controller.pause().stop().destroy()
        WorkoutRecorder.scope = originalScope
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun <T : View> v(id: Int): T = activity.findViewById(id)
    private fun text(id: Int) = v<TextView>(id).text.toString()
    private fun advance(ms: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(ms))

    private fun records(): List<WorkoutRecordEntity> {
        val dates = db.query("SELECT DISTINCT date FROM workout_record", null).use { c -> buildList { while (c.moveToNext()) add(c.getString(0)) } }
        return runBlocking { dates.flatMap { db.workoutRecordDao().getByDate(OwnerId.of(email), it) } }
    }

    /** Start → 시간 끝까지 → 세트 완료 (휴식은 건너뛰기) 를 sets 번 */
    private fun doSets(sets: Int, exerciseMs: Long) {
        repeat(sets) { i ->
            v<Button>(R.id.startButton).performClick()
            advance(exerciseMs + 500)
            v<Button>(R.id.setDoneButton).performClick()
            if (i < sets - 1) v<Button>(R.id.restSkipButton).performClick()
        }
    }

    @Test
    fun 무게를_넣으면_계획에_보이고_기록에_무게와_MET_이_저장된다() {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.newIntent(context, "벤치프레스", 2, 10, null, ExerciseCategory.CHEST, weightKg = 62.5, met = 6.0),
        ).setup()

        assertEquals("2세트 × 10회 · 62.5kg", text(R.id.exercisePlan))
        doSets(2, 2 * 60_000L)

        val r = records().single()
        assertEquals(62.5, r.weightKg!!, 0.0)
        assertEquals(6.0, r.met!!, 0.0)
        assertEquals(1250.0, r.volumeKg!!, 0.0) // 2 × 10 × 62.5
    }

    @Test
    fun 무게를_비우면_맨몸으로_기록된다() {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.newIntent(context, "푸시업", 1, 15, null, ExerciseCategory.CHEST),
        ).setup()

        assertEquals("1세트 × 15회", text(R.id.exercisePlan))
        doSets(1, 2 * 60_000L)

        val r = records().single()
        assertNull(r.weightKg)
        assertNull(r.volumeKg)
        assertNull(r.met)
    }

    @Test
    fun 유산소는_정한_분이_운동시간이고_휴식이_없다() {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.cardioIntent(context, "달리기", 20, null, met = 8.0),
        ).setup()

        assertEquals("유산소 20분", text(R.id.exercisePlan))
        assertEquals("유산소", text(R.id.setProgress))
        assertEquals("20", v<EditText>(R.id.exerciseMinInput).text.toString())
        assertEquals("00", v<EditText>(R.id.exerciseSecInput).text.toString())
        assertEquals(View.GONE, v<View>(R.id.restPanel).visibility)
        assertFalse(v<EditText>(R.id.restMinInput).isEnabled)
        assertEquals("운동 완료", v<Button>(R.id.setDoneButton).text.toString())

        v<Button>(R.id.startButton).performClick()
        assertEquals("운동 중 (일찍 끝내려면 Stop → 운동 완료)", text(R.id.setStatus))
        advance(20 * 60_000L + 500)
        assertEquals("운동 시간 끝! [운동 완료] 를 누르세요", ShadowToast.getTextOfLatestToast())
        v<Button>(R.id.setDoneButton).performClick()

        val r = records().single()
        assertEquals(ExerciseCategory.CARDIO, r.category)
        assertEquals(1, r.sets)
        assertEquals(0, r.reps)
        assertEquals(20 * 60_000L, r.exerciseMs)
        assertEquals(0L, r.restMs)
        assertEquals(8.0, r.met!!, 0.0)
        assertNull(r.weightKg)
        assertEquals("🎉 유산소 완료! (총 운동 20:00)", ShadowToast.getTextOfLatestToast())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 유산소를_일찍_끝내면_실제로_한_시간만_기록된다() {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.cardioIntent(context, "걷기", 30, null, met = 3.5),
        ).setup()

        v<Button>(R.id.startButton).performClick()
        advance(12 * 60_000L)
        v<Button>(R.id.stopButton).performClick()
        v<Button>(R.id.setDoneButton).performClick()

        val ms = records().single().exerciseMs
        assertTrue("$ms", kotlin.math.abs(ms - 12 * 60_000L) <= 50)
    }

    // ---------- 무게 칸 (안내 문구 아래) ----------

    private fun launchStrength(exerciseId: Long? = null) {
        controller = Robolectric.buildActivity(
            TimerActivity::class.java,
            TimerActivity.newIntent(context, "벤치프레스", 2, 10, exerciseId, ExerciseCategory.CHEST),
        ).setup()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private val weight get() = v<EditText>(R.id.weightInput)

    @Test
    fun 근력은_안내문구_아래에_무게칸이_보이고_유산소는_없다() {
        launchStrength()
        assertEquals(View.VISIBLE, v<View>(R.id.weightPanel).visibility)
        assertEquals("Start 를 눌러 1세트를 시작하세요", text(R.id.setStatus))
        val panel = v<View>(R.id.weightPanel)
        val parent = panel.parent as android.view.ViewGroup
        assertEquals(parent.indexOfChild(v(R.id.setStatus)) + 1, parent.indexOfChild(panel)) // 안내 문구 바로 아래
        assertEquals("", weight.text.toString())
        assertEquals("맨몸", weight.hint.toString())
        controller.pause().stop().destroy()

        controller = Robolectric.buildActivity(TimerActivity::class.java, TimerActivity.cardioIntent(context, "달리기", 20)).setup()
        assertEquals(View.GONE, v<View>(R.id.weightPanel).visibility)
    }

    @Test
    fun 무게를_넣으면_계획이_바뀌고_세트중에는_고칠수_없다() {
        launchStrength()
        weight.setText("60")
        assertEquals("2세트 × 10회 · 60kg", text(R.id.exercisePlan))

        v<Button>(R.id.startButton).performClick()
        assertFalse(weight.isEnabled)
        advance(2 * 60_000L + 500)
        v<Button>(R.id.setDoneButton).performClick()
        v<Button>(R.id.restSkipButton).performClick()
        assertTrue(weight.isEnabled) // 다음 세트 시작 전에는 고칠 수 있다
        weight.setText("65")
        doSets(1, 2 * 60_000L)

        assertEquals(65.0, records().single().weightKg!!, 0.0) // 마지막으로 넣은 무게
    }

    @Test
    fun 무게가_잘못되면_시작하지_않는다() {
        launchStrength()
        weight.setText("0")
        v<Button>(R.id.startButton).performClick()

        assertEquals("무게는 0.5~500 kg 로 넣거나, 맨몸 운동이면 비워 두세요", weight.error.toString())
        assertTrue(v<Button>(R.id.startButton).isEnabled) // 아직 세트 시작 전
        assertEquals("2세트 × 10회", text(R.id.exercisePlan))
    }

    @Test
    fun 무게칸은_이_운동의_지난_기록_무게로_채운다() {
        val owner = OwnerId.of(email)
        val benchId = runBlocking { db.exerciseDao().observeVisible(owner).first() }.first { it.name == "벤치프레스" }.id
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = owner, exerciseId = benchId, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = "2026-12-01",
                    startedAt = 5, finishedAt = 6, sets = 3, reps = 10, exerciseMs = 1, restMs = 1, weightKg = 62.5,
                )
            )
        }

        launchStrength(benchId)

        assertEquals("62.5", weight.text.toString())
        assertEquals("2세트 × 10회 · 62.5kg", text(R.id.exercisePlan))
    }

    // ---------- 최고 기록 ----------

    @Test
    fun 지난_기록보다_무거우면_최고_기록_토스트() {
        val owner = OwnerId.of(email)
        val benchId = runBlocking { db.exerciseDao().observeVisible(owner).first() }.first { it.name == "벤치프레스" }.id
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = owner, exerciseId = benchId, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = "2026-12-01",
                    startedAt = 5, finishedAt = 6, sets = 3, reps = 10, exerciseMs = 1, restMs = 1, weightKg = 60.0,
                )
            )
        }
        launchStrength(benchId)
        weight.setText("62.5")
        doSets(2, 2 * 60_000L)
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals("🏆 최고 기록! 62.5kg × 10회", ShadowToast.getTextOfLatestToast())
        assertEquals(2, runBlocking { db.workoutRecordDao().getByExercise(owner, benchId) }.size)
    }

    @Test
    fun 처음_한_운동은_최고_기록_토스트가_없다() {
        val benchId = runBlocking { db.exerciseDao().observeVisible(OwnerId.of(email)).first() }.first { it.name == "벤치프레스" }.id
        launchStrength(benchId)
        weight.setText("62.5")
        doSets(2, 2 * 60_000L)
        shadowOf(Looper.getMainLooper()).idle()

        assertTrue(ShadowToast.getTextOfLatestToast().startsWith("🎉"))
    }
}
