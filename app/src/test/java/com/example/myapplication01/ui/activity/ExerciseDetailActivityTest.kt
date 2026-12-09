package com.example.myapplication01.ui.activity

import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.content.DialogInterface
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AlertDialog
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.ExerciseStepEntity
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.photo.ExercisePhotoStore
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.ui.body.BodyLoadView
import com.example.myapplication01.ui.exercise.VideoLinks
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowToast
import java.io.File
import java.util.Calendar

/** 운동 설명 화면: 주요 부위 · 방법 · 주의할 점 · 영상 · 내 기록 · 시작 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseDetailActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var originalClock: () -> Long
    private lateinit var photoDir: File
    private lateinit var photos: ExercisePhotoStore
    private var controller: ActivityController<ExerciseDetailActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        originalClock = AppClock.now
        AppClock.now = { Calendar.getInstance().apply { clear(); set(2026, Calendar.DECEMBER, 15, 12, 0) }.timeInMillis }
        photoDir = File(context.cacheDir, "detail-test").apply { deleteRecursively(); mkdirs() }
        photos = ExercisePhotoStore(photoDir, FakeCipher())
        ExercisePhotoStore.setInstanceForTesting(photos)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.FEMALE) }
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        ExercisePhotoStore.setInstanceForTesting(null)
        AppClock.now = originalClock
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private fun text(id: Int) = view<TextView>(id).text.toString()

    private fun defaultId(name: String) = runBlocking { db.exerciseDao().observeVisible(owner).first().single { it.name == name }.id }

    private fun open(id: Long) {
        controller = Robolectric.buildActivity(ExerciseDetailActivity::class.java, ExerciseDetailActivity.newIntent(context, id)).setup()
        idle()
    }

    private fun stepViews(): List<View> {
        val container = view<LinearLayout>(R.id.stepsContainer)
        return (0 until container.childCount).map { container.getChildAt(it) }
    }

    /** 오른쪽 위 [고치기]가 보이는지 (AppCompat 메뉴를 직접 만들어 확인) */
    private fun editMenuVisible(): Boolean {
        val menu = androidx.appcompat.view.menu.MenuBuilder(activity)
        activity.onCreateOptionsMenu(menu)
        activity.onPrepareOptionsMenu(menu)
        return menu.findItem(1).isVisible
    }

    private fun lastOpenedUrl() = shadowOf(activity).nextStartedActivity.let {
        assertEquals(Intent.ACTION_VIEW, it.action)
        it.dataString
    }

    // ---------- 기본 운동 ----------

    @Test
    fun 기본운동_벤치프레스는_그림과_함께_3단계_주의할점_검색링크() {
        open(defaultId("벤치프레스"))

        assertEquals("운동 설명", activity.title.toString())
        assertEquals("벤치프레스", text(R.id.exerciseName))
        assertEquals("가슴 · 가슴운동", text(R.id.exerciseSubtitle))
        assertEquals(View.GONE, view<View>(R.id.customBadge).visibility)
        val steps = stepViews()
        assertEquals(3, steps.size)
        assertEquals(3, activity.shownStepCount)
        assertTrue(steps.all { it.findViewById<ImageView>(R.id.stepImage).visibility == View.VISIBLE })
        assertEquals(R.drawable.guide_bench_press_2, shadowOf(steps[1].findViewById<ImageView>(R.id.stepImage).drawable).createdFromResId)
        assertEquals("2", steps[1].findViewById<TextView>(R.id.stepNumber).text.toString())
        assertTrue(steps[0].findViewById<TextView>(R.id.stepText).text.startsWith("벤치에 누워"))
        assertEquals("• 엉덩이를 벤치에서 띄우지 않기\n• 바벨을 가슴에 튕기지 않기\n• 무거운 무게는 보조자와 함께", text(R.id.cautionText))
        assertEquals("유튜브에서 '벤치프레스 운동 자세' 검색", text(R.id.videoLinkText))
        assertEquals("아직 이 운동 기록이 없어요", text(R.id.historyText))
        assertFalse(editMenuVisible()) // 기본 운동은 고치기 없음
    }

    @Test
    fun 주요부위는_프로필과_같은_성별_그림에_그_부위만_강조() {
        open(defaultId("스쿼트"))

        for (id in listOf(R.id.targetFront, R.id.targetBack)) {
            val body = view<BodyLoadView>(id)
            assertEquals(Sex.FEMALE, body.sex)
            assertEquals(setOf(ExerciseCategory.LEG), body.highlight)
        }
    }

    @Test
    fun 그림이_아직_없는_기본운동은_글만() {
        open(defaultId("스쿼트"))

        val steps = stepViews()
        assertEquals(3, steps.size)
        assertTrue(steps.all { it.findViewById<ImageView>(R.id.stepImage).visibility == View.GONE })
    }

    @Test
    fun 영상보기와_다른영상찾기는_유튜브_검색() {
        open(defaultId("벤치프레스"))

        view<Button>(R.id.watchVideoButton).performClick()
        assertEquals(VideoLinks.searchUrl("벤치프레스 운동 자세"), lastOpenedUrl())

        view<Button>(R.id.searchVideoButton).performClick()
        assertEquals(VideoLinks.searchUrl("벤치프레스 운동 자세"), lastOpenedUrl())
    }

    private fun changeLink(input: String, button: Int = DialogInterface.BUTTON_POSITIVE) {
        view<Button>(R.id.editLinkButton).performClick()
        val dialog = ShadowDialog.getLatestDialog() as AlertDialog
        dialog.findViewById<EditText>(R.id.videoLinkInput)!!.setText(input)
        dialog.getButton(button).performClick()
        idle()
    }

    @Test
    fun 링크를_바꾸면_그_링크를_열고_다른영상찾기는_여전히_검색() {
        val id = defaultId("벤치프레스")
        open(id)

        changeLink("youtu.be/abc")

        assertEquals("https://youtu.be/abc", runBlocking { db.exerciseDao().getById(id) }!!.videoUrl)
        assertEquals("내가 넣은 링크: https://youtu.be/abc", text(R.id.videoLinkText))
        assertEquals("영상 링크를 저장했어요", ShadowToast.getTextOfLatestToast())
        view<Button>(R.id.watchVideoButton).performClick()
        assertEquals("https://youtu.be/abc", lastOpenedUrl())
        view<Button>(R.id.searchVideoButton).performClick()
        assertEquals(VideoLinks.searchUrl("벤치프레스 운동 자세"), lastOpenedUrl())
    }

    @Test
    fun 잘못된_링크는_저장하지_않는다() {
        val id = defaultId("벤치프레스")
        open(id)

        changeLink("intent://evil")

        assertNull(runBlocking { db.exerciseDao().getById(id) }!!.videoUrl)
        assertEquals("http:// 또는 https:// 로 시작하는 영상 주소를 넣어 주세요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 링크를_지우면_다시_검색() {
        val id = defaultId("벤치프레스")
        runBlocking { db.exerciseDao().setVideoUrl(id, "https://youtu.be/abc") }
        open(id)

        changeLink("", DialogInterface.BUTTON_NEUTRAL)

        assertNull(runBlocking { db.exerciseDao().getById(id) }!!.videoUrl)
        assertEquals("유튜브에서 '벤치프레스 운동 자세' 검색", text(R.id.videoLinkText))
    }

    @Test
    fun 내기록은_이_운동의_기록으로_요약() {
        val id = defaultId("벤치프레스")
        fun record(date: String, started: Long) = WorkoutRecordEntity(
            ownerId = owner, exerciseId = id, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = date,
            startedAt = started, finishedAt = started + 1, sets = 4, reps = 8, exerciseMs = 1L, restMs = 1L,
        )
        runBlocking {
            db.workoutRecordDao().insert(record("2026-12-10", 1))
            db.workoutRecordDao().insert(record("2026-12-12", 2))
        }

        open(id)

        assertEquals("마지막: 12/12 (3일 전) · 지금까지 2일 · 최근 4세트 × 8회\n최고: 한 세트 8회", text(R.id.historyText))
    }

    @Test
    fun 시작을_누르면_정한_세트_횟수로_타이머() {
        val id = defaultId("벤치프레스")
        open(id)
        view<EditText>(R.id.setsInput).setText("4")
        view<EditText>(R.id.repsInput).setText("12")

        view<Button>(R.id.startButton).performClick()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(TimerActivity::class.java.name, started.component?.className)
        assertEquals(
            TimerActivity.newIntent(context, "벤치프레스", 4, 12, id, ExerciseCategory.CHEST).extras.toString(),
            started.extras.toString(),
        )
    }

    @Test
    fun 세트가_잘못되면_시작하지_않는다() {
        open(defaultId("벤치프레스"))
        view<EditText>(R.id.setsInput).setText("0")

        view<Button>(R.id.startButton).performClick()

        assertNull(shadowOf(activity).nextStartedActivity)
        assertTrue(view<EditText>(R.id.setsInput).error != null)
    }

    // ---------- 내 운동 ----------

    private fun insertCustom(): Long = runBlocking {
        db.exerciseDao().insert(
            ExerciseEntity(
                ownerId = owner, name = "레그프레스", category = ExerciseCategory.LEG, description = "하체 머신",
                caution = "무릎을 펴서 잠그지 않기\n\n  천천히 내리기 ", videoUrl = "https://youtu.be/leg",
            )
        )
    }

    @Test
    fun 내운동은_직접넣은_사진과_설명_주의할점_링크() {
        val id = insertCustom()
        val photoPath = photos.save(Bitmap.createBitmap(30, 20, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }, owner, id, 1)
        runBlocking {
            db.exerciseStepDao().insertAll(
                listOf(
                    ExerciseStepEntity(exerciseId = id, stepNo = 1, photoPath = photoPath, description = "등을 대고 앉아요"),
                    ExerciseStepEntity(exerciseId = id, stepNo = 3, description = "천천히 밀어요"),
                )
            )
        }

        open(id)

        assertEquals(View.VISIBLE, view<View>(R.id.customBadge).visibility)
        val steps = stepViews()
        assertEquals(2, steps.size)
        assertEquals(View.VISIBLE, steps[0].findViewById<ImageView>(R.id.stepImage).visibility)
        assertEquals(View.GONE, steps[1].findViewById<ImageView>(R.id.stepImage).visibility)
        assertEquals("2", steps[1].findViewById<TextView>(R.id.stepNumber).text.toString()) // 화면에는 순서대로 번호
        assertEquals("천천히 밀어요", steps[1].findViewById<TextView>(R.id.stepText).text.toString())
        assertEquals("• 무릎을 펴서 잠그지 않기\n• 천천히 내리기", text(R.id.cautionText))
        assertEquals("내가 넣은 링크: https://youtu.be/leg", text(R.id.videoLinkText))
        assertTrue(editMenuVisible())
    }

    @Test
    fun 내운동에_방법이_없으면_고치기_안내_주의할점은_숨김() {
        val id = runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "케이블", category = ExerciseCategory.CHEST)) }

        open(id)

        assertTrue(stepViews().isEmpty())
        assertEquals("아직 운동 방법이 없어요. 오른쪽 위 [고치기]에서 사진과 설명을 넣어 보세요", text(R.id.noStepsText))
        assertEquals(View.GONE, view<View>(R.id.cautionTitle).visibility)
    }

    @Test
    fun 고치기를_누르면_운동고치기_화면() {
        val id = insertCustom()
        open(id)

        shadowOf(activity).clickMenuItem(1)

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(ExerciseEditActivity::class.java.name, started.component?.className)
        assertEquals(id, started.getLongExtra("exercise_id", -1))
    }

    @Test
    fun 다른계정의_운동은_열지_않는다() {
        val id = runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = "someone-else", name = "남의운동", category = ExerciseCategory.ARM)) }

        open(id)

        assertTrue(activity.isFinishing)
        assertEquals("운동을 찾을 수 없어요", ShadowToast.getTextOfLatestToast())
    }

    // ---------- 무게 · 유산소 (DB 버전 7) ----------

    @Test
    fun 유산소는_분칸만_있고_주요부위_그림을_숨긴다() {
        open(defaultId("줄넘기"))

        assertEquals(View.GONE, view<View>(R.id.strengthInputs).visibility)
        assertEquals(View.VISIBLE, view<View>(R.id.cardioInputs).visibility)
        assertEquals(View.GONE, view<View>(R.id.targetRow).visibility)
        assertEquals(View.GONE, view<View>(R.id.targetTitle).visibility)

        view<EditText>(R.id.minutesInput).setText("15")
        view<View>(R.id.startButton).performClick()
        val started = shadowOf(activity).nextStartedActivity
        assertEquals(15, started.getIntExtra("exercise_minutes", 0))
        assertEquals(11.0, started.getDoubleExtra("exercise_met", -1.0), 0.0)
    }

    @Test
    fun 근력은_세트_횟수만_넣고_내기록에_무게가_보인다() {
        val id = defaultId("스쿼트")
        runBlocking {
            db.workoutRecordDao().insert(
                WorkoutRecordEntity(
                    ownerId = owner, exerciseId = id, exerciseName = "스쿼트", category = ExerciseCategory.LEG, date = "2026-12-01",
                    startedAt = 1, finishedAt = 2, sets = 3, reps = 8, exerciseMs = 1, restMs = 1, weightKg = 80.0,
                )
            )
        }
        open(id)

        assertEquals(View.VISIBLE, view<View>(R.id.strengthInputs).visibility)
        assertTrue(text(R.id.historyText).contains("최근 3세트 × 8회 · 80kg\n"))
        assertTrue(text(R.id.historyText).endsWith("최고: 80kg × 8회 · 볼륨 1,920kg"))

        view<View>(R.id.startButton).performClick()
        assertEquals(-1.0, shadowOf(activity).nextStartedActivity.getDoubleExtra("exercise_weight", 0.0), 0.0)
    }

    // ---------- 삭제 ([고치기] 옆) ----------

    private fun menuItem(id: Int): android.view.MenuItem {
        val menu = androidx.appcompat.view.menu.MenuBuilder(activity)
        activity.onCreateOptionsMenu(menu)
        activity.onPrepareOptionsMenu(menu)
        return menu.findItem(id)
    }

    @Test
    fun 삭제는_내운동에만_고치기_옆에_있다() {
        open(insertCustom())
        assertEquals("고치기", menuItem(1).title.toString())
        assertEquals("삭제", menuItem(2).title.toString())
        assertTrue(menuItem(2).isVisible)
        controller!!.pause().stop().destroy()

        open(defaultId("벤치프레스"))
        assertFalse(menuItem(2).isVisible)
    }

    @Test
    fun 삭제를_누르면_묻고_지우면_목록에서_숨기고_닫는다() {
        val id = insertCustom()
        open(id)

        shadowOf(activity).clickMenuItem(2)
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        assertTrue(dialog.isShowing)
        dialog.getButton(android.content.DialogInterface.BUTTON_POSITIVE).performClick()
        idle()

        assertTrue(runBlocking { db.exerciseDao().getById(id) }!!.isDeleted)
        assertEquals("'레그프레스' 운동을 지웠어요", org.robolectric.shadows.ShadowToast.getTextOfLatestToast())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 삭제를_취소하면_그대로() {
        val id = insertCustom()
        open(id)

        shadowOf(activity).clickMenuItem(2)
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog() as androidx.appcompat.app.AlertDialog
        dialog.getButton(android.content.DialogInterface.BUTTON_NEGATIVE).performClick()
        idle()

        assertFalse(runBlocking { db.exerciseDao().getById(id) }!!.isDeleted)
        assertFalse(activity.isFinishing)
    }
}
