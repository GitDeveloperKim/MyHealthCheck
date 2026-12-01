package com.example.myapplication01.ui.fragment

import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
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
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.body.BodyLoadView
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.util.Calendar

/** 프로필: body 그림 부하 표시 + 부하 요약 + 오늘의 추천 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileLoadTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private var controller: ActivityController<MainActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    /** 오늘 = 2026-12-15 12:00 */
    private val fixedNow = Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { fixedNow }
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun launch(sex: Sex = Sex.MALE) {
        PreferenceManager.saveProfile(context, age = 30, heightCm = 175f, weightKg = 70f, sex = sex)
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private val body get() = view<BodyLoadView>(R.id.mainImageView)
    private fun summary() = view<TextView>(R.id.loadSummary).text.toString()
    private fun recommendation() = view<TextView>(R.id.recommendText).text.toString()

    private fun insert(date: String, category: ExerciseCategory, name: String = category.label) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = name, category = category, date = date,
                startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = 1L, restMs = 1L,
            )
        )
    }

    @Test
    fun 어제까지_연속으로_운동한_부위가_색으로_칠해진다() {
        insert("2026-12-14", ARM) // 어제만 → 노랑
        insert("2026-12-14", CHEST); insert("2026-12-13", CHEST) // 2일 → 주황
        insert("2026-12-14", ABS); insert("2026-12-13", ABS); insert("2026-12-12", ABS) // 3일 → 빨강
        insert("2026-12-15", BACK) // 오늘 → 부하 아님

        launch()

        assertEquals(LoadLevel.YELLOW, body.loads[ARM])
        assertEquals(LoadLevel.ORANGE, body.loads[CHEST])
        assertEquals(LoadLevel.RED, body.loads[ABS])
        assertEquals(LoadLevel.NONE, body.loads[BACK])
        assertEquals("배 3일 연속 🔴 · 가슴 2일 연속 🟠 · 팔 어제 🟡", summary())
    }

    @Test
    fun 다리_등은_그림에_없어도_요약글에는_나온다() {
        insert("2026-12-14", LEG); insert("2026-12-13", LEG); insert("2026-12-12", LEG)

        launch()

        assertEquals(LoadLevel.RED, body.loads[LEG])
        assertEquals("다리 3일 연속 🔴", summary())
    }

    @Test
    fun 추천은_회복필요_부위와_오늘_한_부위를_빼고_가장_오래쉰_부위의_운동() {
        insert("2026-12-14", CHEST); insert("2026-12-13", CHEST) // 회복 필요
        insert("2026-12-15", ABS) // 오늘 함
        insert("2026-12-10", LEG)
        insert("2026-12-12", ARM)
        // 등은 한 번도 안 함 → 등 운동 추천

        launch()

        val text = recommendation()
        assertTrue(text, text.startsWith("가슴은 2일 연속 운동해서 회복이 필요해요.\n오늘은 "))
        assertTrue(text, text.endsWith("데드리프트를 추천합니다.") || text.endsWith("렛풀다운을 추천합니다."))
    }

    @Test
    fun 기록이_없으면_요약없음_안내와_추천() {
        launch()

        assertEquals("어제는 운동한 부위가 없어요", summary())
        assertTrue(recommendation(), recommendation().matches(Regex("오늘은 .+(을|를) 추천합니다\\.")))
        assertTrue(body.loads.values.all { it == LoadLevel.NONE })
    }

    @Test
    fun 운동을_완료하면_추천이_바로_바뀐다() {
        // 등 · 배 · 팔 · 다리는 예전에 했고 가슴만 한 번도 안 함 → 벤치프레스
        insert("2026-12-01", BACK); insert("2026-12-01", ABS); insert("2026-12-01", ARM); insert("2026-12-01", LEG)
        launch()
        assertEquals("오늘은 벤치프레스를 추천합니다.", recommendation())

        insert("2026-12-15", CHEST) // 오늘 가슴 운동 완료
        idle()

        assertTrue(recommendation(), !recommendation().contains("벤치프레스"))
    }

    @Test
    fun 다른화면에_다녀와도_같은날은_같은추천() {
        launch()
        val first = recommendation()

        activity.findViewById<View>(R.id.recordButton).performClick()
        idle()
        activity.findViewById<View>(R.id.profileButton).performClick()
        idle()

        assertEquals(first, recommendation())
    }

    @Test
    fun 여성이면_여성_그림에_칠한다() {
        insert("2026-12-14", CHEST)

        launch(Sex.FEMALE)

        assertEquals(Sex.FEMALE, body.sex)
        assertEquals(LoadLevel.YELLOW, body.loads[CHEST])
    }
}
