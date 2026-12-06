package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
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
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Calendar

/** 2차 5단계: 프로필의 오늘 권장 섭취량 · 운동으로 쓴 kcal 요약 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ProfileEnergyTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var photoDir: File
    private var controller: ActivityController<MainActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val today = "2026-12-15"

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis }
        photoDir = File(context.cacheDir, "profile-energy-test").apply { deleteRecursively(); mkdirs() }
        MealPhotoStore.setInstanceForTesting(MealPhotoStore(photoDir, FakeCipher()))
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        MealPhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    private fun launch() {
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun text(id: Int) = activity.findViewById<TextView>(id).text.toString()
    private fun visible(id: Int) = activity.findViewById<View>(id).visibility == View.VISIBLE

    private fun workout(date: String, name: String, category: ExerciseCategory, minutes: Int) = runBlocking {
        db.workoutRecordDao().insert(
            WorkoutRecordEntity(
                ownerId = owner, exerciseId = null, exerciseName = name, category = category, date = date,
                startedAt = 1L, finishedAt = 2L, sets = 3, reps = 10, exerciseMs = minutes * 60_000L, restMs = 300_000L,
            )
        )
    }

    private fun eat(type: MealType, name: String) = runBlocking {
        DietRepository(db, MealPhotoStore.get(context))
            .addFood(owner, today, type, FoodCatalog.get(context).foods.single { it.name == name }, 1.0)
    }

    @Test
    fun 기록이_없으면_기본_활동계수로_권장량만_보여준다() {
        launch()

        assertEquals("약 1,980 kcal", text(R.id.intakeValue)) // BMR 1,648.75 × 1.2
        assertEquals("오늘 먹은 것: 아직 입력 안 함", text(R.id.intakeSub))
        assertEquals("약 0 kcal", text(R.id.burnedValue))
        assertEquals("오늘은 아직 운동 기록이 없어요", text(R.id.burnedSub))
        assertEquals("최근 7일 중 0일 운동 → 활동 계수 1.2 · 모두 추정치예요", text(R.id.energyNote))
    }

    @Test
    fun 운동한_날과_오늘_운동_먹은_것을_반영한다() {
        workout(today, "벤치프레스", ExerciseCategory.CHEST, 12)
        workout(today, "크런치", ExerciseCategory.ABS, 6)
        workout(today, "스쿼트", ExerciseCategory.LEG, 6)
        workout("2026-12-13", "데드리프트", ExerciseCategory.BACK, 10)
        workout("2026-12-10", "데드리프트", ExerciseCategory.BACK, 10)
        workout("2026-12-08", "데드리프트", ExerciseCategory.BACK, 10) // 7일 밖
        eat(MealType.LUNCH, "김치찌개") // 230
        eat(MealType.LUNCH, "쌀밥") // 315
        launch()

        assertEquals("약 2,270 kcal", text(R.id.intakeValue)) // 3일 운동 → × 1.375
        assertEquals("오늘 먹은 것 545 kcal · 24%", text(R.id.intakeSub))
        assertEquals("약 212 kcal", text(R.id.burnedValue)) // 운동 + 휴식 5분: 5×70×17/60 + 3.8×70×11/60 + 5×70×11/60 = 99.2 + 48.8 + 64.2
        assertEquals("벤치프레스 · 크런치 외 1개 24분", text(R.id.burnedSub))
        assertEquals("최근 7일 중 3일 운동 → 활동 계수 1.375 · 모두 추정치예요", text(R.id.energyNote))
    }

    @Test
    fun 화면을_연_채로_운동하거나_먹으면_바로_바뀐다() {
        launch()

        workout(today, "벤치프레스", ExerciseCategory.CHEST, 0) // 1분 미만
        eat(MealType.DINNER, "라면")
        idle()

        assertEquals("약 2,270 kcal", text(R.id.intakeValue)) // 오늘 운동 → 1일 → × 1.375
        assertEquals("오늘 먹은 것 500 kcal · 22%", text(R.id.intakeSub))
        assertEquals("벤치프레스 1분 미만", text(R.id.burnedSub))
    }

    @Test
    fun 안먹음만_기록한_날은_0kcal_로() {
        runBlocking { DietRepository(db, MealPhotoStore.get(context)).setSkipped(owner, today, MealType.BREAKFAST, true) }
        launch()

        assertEquals("오늘 먹은 것 0 kcal · 0%", text(R.id.intakeSub))
    }

    @Test
    fun 몸무게를_바꾸고_돌아오면_다시_계산한다() {
        launch()
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 80f, sex = Sex.MALE) }

        controller!!.pause().stop()
        controller!!.start().resume()
        idle()

        assertEquals("약 2,100 kcal", text(R.id.intakeValue)) // (1,648.75 + 100) × 1.2 = 2,098.5
        assertEquals(true, visible(R.id.intakeSub))
    }

    // ---------- BMI 한 줄 (활동 계수 아래) ----------

    @Test
    fun 활동계수_아래에_BMI와_높고_낮음을_보여준다() {
        launch()
        assertEquals(true, visible(R.id.bmiNote))
        assertEquals("BMI 22.9 · 보통 (보통 18.5~22.9)", text(R.id.bmiNote)) // 175cm 70kg
    }

    @Test
    fun 몸무게를_바꾸고_돌아오면_BMI도_바뀐다() {
        launch()
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 80f, sex = Sex.MALE) }

        controller!!.pause().stop()
        controller!!.start().resume()
        idle()

        assertEquals("BMI 26.1 · 높음 (보통 18.5~22.9)", text(R.id.bmiNote))
    }

    @Test
    fun 신체정보가_없으면_BMI를_숨긴다() {
        PreferenceManager.saveUser(context, email = "new@example.com", name = "새 사람", photoUrl = null)
        launch()
        assertEquals(false, visible(R.id.bmiNote))
    }
}
