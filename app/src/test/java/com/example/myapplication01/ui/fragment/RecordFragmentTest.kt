package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import com.google.android.material.bottomnavigation.BottomNavigationView
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.TextView
import androidx.recyclerview.widget.RecyclerView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.PhotoImages
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.adapter.RecordAdapter
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import androidx.appcompat.app.AlertDialog
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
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
import java.io.File
import java.util.Calendar
import java.util.TimeZone

/** 기록 화면 (오늘의 오운완): 메인의 [기록] 버튼, 오늘의 사진, 오늘의 기록 목록, 지난 날짜 보기 전용 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class RecordFragmentTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)
    private val today get() = RecordDates.of(System.currentTimeMillis())

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        PhotoStore.setInstanceForTesting(PhotoStore(context.filesDir, FakeCipher(), db.dailyPhotoDao()))
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppDispatchers.io = originalIo
        PhotoStore.setInstanceForTesting(null)
        AppDatabase.setInstanceForTesting(null)
        db.close()
        File(context.filesDir, PhotoStore.PHOTO_DIR).deleteRecursively()
    }

    // ---------- 도우미 ----------

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    /**
     * 조건이 맞을 때까지 메인 스레드 작업을 돌린다 (최대 2초).
     * ListAdapter 는 목록 차이를 백그라운드 스레드에서 계산한 뒤 메인 스레드에 반영하므로 바로 반영되지 않을 수 있다.
     */
    private fun idleUntil(condition: () -> Boolean) {
        repeat(200) {
            idle()
            if (condition()) return
            Thread.sleep(10)
        }
        idle()
    }

    private fun openRecord() {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_records
        idle()
    }

    private fun currentFragment() = activity.supportFragmentManager.findFragmentById(R.id.fragment_view)

    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private fun record(name: String, startedAt: Long, date: String = today, ownerId: String = owner, category: ExerciseCategory = ExerciseCategory.CHEST) =
        WorkoutRecordEntity(
            ownerId = ownerId, exerciseId = null, exerciseName = name, category = category, date = date,
            startedAt = startedAt, finishedAt = startedAt + 60_000, sets = 3, reps = 10, exerciseMs = 360_000, restMs = 120_000,
        )

    private fun insert(vararg records: WorkoutRecordEntity) = runBlocking { records.forEach { db.workoutRecordDao().insert(it) } }

    private fun listedNames(): List<String> {
        val list = view<RecyclerView>(R.id.recordList)
        list.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2000, View.MeasureSpec.EXACTLY))
        list.layout(0, 0, 1080, 2000)
        return (0 until list.childCount).map { list.getChildAt(it).findViewById<TextView>(R.id.recordName).text.toString() }
    }

    /** 갤러리에서 고른 사진처럼 content Uri 로 등록 (Robolectric 은 등록한 Uri 만 열 수 있다) */
    private fun pickedImage(w: Int = 600, h: Int = 400): Uri {
        val file = File(context.cacheDir, "picked.jpg")
        file.writeBytes(PhotoImages.toJpeg(Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }))
        val uri = Uri.parse("content://media/picked/1")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { java.io.FileInputStream(file) }
        return uri
    }

    // ---------- 메인 화면 ----------

    @Test
    fun 아래탭_세번째는_기록보기이고_누르면_기록화면이_열린다() {
        assertEquals("기록 보기", view<BottomNavigationView>(R.id.bottomNav).menu.getItem(2).title.toString())

        openRecord()

        assertTrue(currentFragment() is RecordFragment)
        assertEquals("오늘의 오운완", view<TextView>(R.id.recordTitle).text.toString())
        assertEquals(RecordFragment.prettyDateWithWeekday(today), view<TextView>(R.id.recordDate).text.toString())
    }

    @Test
    fun 화면내용과_아래탭은_겹치지_않는다() {
        val container = view<View>(R.id.fragment_view)
        val nav = view<View>(R.id.bottomNav)

        assertTrue(nav.parent === container.parent)
    }

    // ---------- 오늘의 사진 ----------

    @Test
    fun 사진이_없으면_일러스트카드와_안내문구가_보인다() {
        openRecord()

        assertEquals(View.VISIBLE, view<View>(R.id.placeholderContent).visibility)
        assertEquals(View.VISIBLE, view<View>(R.id.placeholderBody).visibility)
        assertEquals(View.VISIBLE, view<View>(R.id.cameraCircle).visibility)
        assertEquals("오늘의 오운완 📸", view<TextView>(R.id.placeholderTitle).text.toString())
        assertEquals("운동 후 모습을 남겨보세요", view<TextView>(R.id.placeholderMessage).text.toString())
        assertEquals(View.GONE, view<View>(R.id.photoView).visibility)
    }

    @Test
    fun 사진카드를_누르면_갤러리_사진선택이_열린다() {
        openRecord()

        view<View>(R.id.photoCard).performClick()

        assertNotNull(shadowOf(activity).nextStartedActivityForResult)
    }

    @Test
    fun 고른_사진이_오늘의_사진으로_저장되고_화면에_보인다() {
        openRecord()

        (currentFragment() as RecordFragment).onPhotoPicked(pickedImage())
        idle()

        assertEquals(View.VISIBLE, view<View>(R.id.photoView).visibility)
        assertEquals(View.GONE, view<View>(R.id.placeholderContent).visibility)
        assertEquals("${RecordFragment.prettyDate(today)} 오운완", view<TextView>(R.id.dateBadge).text.toString())
        assertEquals(View.VISIBLE, view<View>(R.id.photoHint).visibility)
        assertTrue(File(context.filesDir, PhotoStore.relativePath(owner, today)).exists())
    }

    @Test
    fun 다시_들어와도_오늘의_사진이_보인다() {
        openRecord()
        (currentFragment() as RecordFragment).onPhotoPicked(pickedImage())
        idle()

        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = R.id.nav_profile
        idle()
        openRecord()

        assertEquals(View.VISIBLE, view<View>(R.id.photoView).visibility)
    }

    // ---------- 오늘의 기록 목록 ----------

    @Test
    fun 기록이_없으면_안내와_운동목록_버튼이_보인다() {
        openRecord()

        assertEquals(View.VISIBLE, view<View>(R.id.emptyView).visibility)
        assertEquals("아직 오늘 운동 기록이 없어요", view<TextView>(R.id.emptyMessage).text.toString())
    }

    @Test
    fun 운동목록으로_버튼을_누르면_운동목록이_열린다() {
        openRecord()

        view<Button>(R.id.goExerciseListButton).performClick()
        idle()

        assertTrue(currentFragment() is InputFragment)
        assertEquals(InputFragment.TAB_HEALTH, (currentFragment() as InputFragment).selectedTab)
    }

    @Test
    fun 오늘_기록만_운동한_시간_순서대로_보인다() {
        val now = System.currentTimeMillis()
        insert(
            record("스쿼트", startedAt = now - 1_000),
            record("벤치프레스", startedAt = now - 3_000),
            record("어제운동", startedAt = now - 86_400_000, date = "2000-01-01"),
            record("남의운동", startedAt = now - 2_000, ownerId = "someone-else"),
        )

        openRecord()

        assertEquals(View.GONE, view<View>(R.id.emptyView).visibility)
        assertEquals(listOf("벤치프레스", "스쿼트"), listedNames())
    }

    @Test
    fun 운동완료로_기록이_추가되면_목록이_바로_갱신된다() {
        openRecord()
        assertEquals(View.VISIBLE, view<View>(R.id.emptyView).visibility)

        insert(record("데드리프트", startedAt = System.currentTimeMillis(), category = ExerciseCategory.BACK))
        idleUntil { listedNames().isNotEmpty() }

        assertEquals(View.GONE, view<View>(R.id.emptyView).visibility)
        assertEquals(listOf("데드리프트"), listedNames())
    }

    @Test
    fun 기록_한줄에_부위_날짜시간_세트_횟수_운동시간_휴식시간이_보인다() {
        val startedAt = System.currentTimeMillis()
        insert(record("벤치프레스", startedAt = startedAt))
        openRecord()
        listedNames()

        val item = view<RecyclerView>(R.id.recordList).getChildAt(0)
        assertEquals("가슴", item.findViewById<TextView>(R.id.recordCategory).text.toString())
        assertEquals(RecordAdapter.formatWhen(startedAt), item.findViewById<TextView>(R.id.recordWhen).text.toString())
        assertEquals("3세트 × 10회 · 운동 06:00 · 휴식 02:00", item.findViewById<TextView>(R.id.recordDetail).text.toString())
    }

    // ---------- 기록 지우기 (길게 누르기) ----------

    private fun longPressFirst() {
        listedNames()
        view<RecyclerView>(R.id.recordList).getChildAt(0).performLongClick()
        idle()
    }

    private fun latestDialog() = ShadowDialog.getLatestDialog() as AlertDialog

    /** 지운 뒤 아래에 뜨는 "운동 기록을 지웠어요 [되돌리기]" */
    private fun snackbarText(): String? =
        activity.window.decorView.findViewById<TextView>(com.google.android.material.R.id.snackbar_text)?.text?.toString()

    private fun snackbarAction(): TextView? =
        activity.window.decorView.findViewById(com.google.android.material.R.id.snackbar_action)

    private fun deleteFirst() {
        longPressFirst()
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { snackbarText() != null }
    }

    @Test
    fun 되돌리기를_누르면_같은_기록이_다시_생긴다() {
        val now = System.currentTimeMillis()
        insert(record("벤치프레스", startedAt = now - 60_000), record("스쿼트", startedAt = now, category = ExerciseCategory.LEG))
        val before = runBlocking { db.workoutRecordDao().getByDate(owner, today) }
        openRecord()
        listedNames()

        deleteFirst()
        idleUntil { listedNames() == listOf("스쿼트") }
        snackbarAction()!!.performClick()
        idleUntil { listedNames() == listOf("벤치프레스", "스쿼트") }

        assertEquals(before, runBlocking { db.workoutRecordDao().getByDate(owner, today) })
    }

    @Test
    fun 운동이_DB에서_없어졌으면_운동_연결만_빼고_되살린다() {
        val exerciseId = runBlocking {
            db.exerciseDao().insert(com.example.myapplication01.data.db.ExerciseEntity(ownerId = owner, name = "케이블", category = ExerciseCategory.CHEST))
        }
        val original = record("케이블", startedAt = 1_000L).copy(id = 77, exerciseId = exerciseId)
        insert(original)
        runBlocking {
            db.workoutRecordDao().delete(owner, 77)
            db.openHelper.writableDatabase.execSQL("DELETE FROM exercise WHERE id = $exerciseId")
            com.example.myapplication01.data.WorkoutRecorder.restore(context, original)
        }
        val restored = runBlocking { db.workoutRecordDao().getByDate(owner, today) }.single()
        assertEquals(77L, restored.id)
        assertEquals(null, restored.exerciseId)
        assertEquals("케이블", restored.exerciseName)
    }

    @Test
    fun 기록이_있으면_누르면_고치고_길게_누르면_지울_수_있다는_안내가_보인다() {
        openRecord()
        assertEquals(View.GONE, view<View>(R.id.recordDeleteHint).visibility)

        insert(record("벤치프레스", startedAt = System.currentTimeMillis()))
        idleUntil { listedNames().isNotEmpty() }
        assertEquals(View.VISIBLE, view<View>(R.id.recordDeleteHint).visibility)
        assertEquals("누르면 고치고, 길게 누르면 지울 수 있어요", view<TextView>(R.id.recordDeleteHint).text.toString())
    }

    @Test
    fun 길게_누르고_지우기를_누르면_그_기록만_지운다() {
        val now = System.currentTimeMillis()
        insert(record("벤치프레스", startedAt = now - 60_000), record("스쿼트", startedAt = now, category = ExerciseCategory.LEG))
        openRecord()
        assertEquals(listOf("벤치프레스", "스쿼트"), listedNames())

        longPressFirst()
        val dialog = latestDialog()
        assertEquals("이 운동 기록을 지울까요?", dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        val message = dialog.findViewById<TextView>(android.R.id.message)!!.text.toString()
        assertTrue(message, message.startsWith("벤치프레스 · ${RecordAdapter.formatWhen(now - 60_000)}\n3세트 × 10회"))

        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { listedNames() == listOf("스쿼트") }
        assertEquals(listOf("스쿼트"), runBlocking { db.workoutRecordDao().getByDate(owner, today) }.map { it.exerciseName })
        assertEquals("운동 기록을 지웠어요", snackbarText())
        assertEquals("되돌리기", snackbarAction()!!.text.toString())
    }

    @Test
    fun 취소하면_지우지_않는다() {
        insert(record("벤치프레스", startedAt = System.currentTimeMillis()))
        openRecord()
        longPressFirst()
        latestDialog().getButton(AlertDialog.BUTTON_NEGATIVE).performClick()
        idle()
        assertEquals(listOf("벤치프레스"), listedNames())
        assertEquals(1, runBlocking { db.workoutRecordDao().getByDate(owner, today) }.size)
    }

    @Test
    fun 지우면_빈_화면_안내로_돌아간다() {
        insert(record("벤치프레스", startedAt = System.currentTimeMillis()))
        openRecord()
        longPressFirst()
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { view<View>(R.id.emptyView).visibility == View.VISIBLE }
        assertEquals(View.GONE, view<View>(R.id.recordDeleteHint).visibility)
    }

    @Test
    fun 지난_날짜_기록도_지울_수_있다() {
        insert(record("렛풀다운", startedAt = 1_000L, date = "2026-11-30", category = ExerciseCategory.BACK))
        openPastDate("2026-11-30")
        longPressFirst()
        latestDialog().getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { runBlocking { db.workoutRecordDao().getByDate(owner, "2026-11-30") }.isEmpty() }
        assertEquals("이날은 운동 기록이 없어요", view<TextView>(R.id.emptyMessage).text.toString())
    }

    @Test
    fun 다른_계정의_기록은_지우지_않는다() {
        val other = OwnerId.of("other@example.com")
        val id = runBlocking { db.workoutRecordDao().insert(record("벤치프레스", startedAt = 1_000L, ownerId = other)) }
        assertEquals(0, runBlocking { db.workoutRecordDao().delete(owner, id) })
        assertEquals(1, runBlocking { db.workoutRecordDao().getByDate(other, today) }.size)
    }

    // ---------- 운동 기록 고치기 (눌러서) ----------

    private fun tapFirst() {
        listedNames()
        view<RecyclerView>(R.id.recordList).getChildAt(0).performClick()
        idle()
    }

    private fun editText(dialog: AlertDialog, id: Int) = dialog.findViewById<android.widget.EditText>(id)!!

    private fun only(date: String = today) = runBlocking { db.workoutRecordDao().getByDate(owner, date) }.single()

    @Test
    fun 누르면_세트_횟수_무게를_고친다() {
        insert(record("벤치프레스", startedAt = 1_000L).copy(weightKg = 60.0))
        openRecord()
        tapFirst()
        val dialog = latestDialog()
        assertEquals("벤치프레스 기록 고치기", dialog.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        assertEquals("3", editText(dialog, R.id.editSetsInput).text.toString())
        assertEquals("10", editText(dialog, R.id.editRepsInput).text.toString())
        assertEquals("60", editText(dialog, R.id.editWeightInput).text.toString())
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.editCardioRow)!!.visibility)

        editText(dialog, R.id.editSetsInput).setText("4")
        editText(dialog, R.id.editRepsInput).setText("8")
        editText(dialog, R.id.editWeightInput).setText("62.5")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()

        val saved = only()
        assertEquals(listOf(4, 8), listOf(saved.sets, saved.reps))
        assertEquals(62.5, saved.weightKg!!, 0.0)
        // 이름 · 날짜 · 시각 · 시간은 그대로
        assertEquals("벤치프레스", saved.exerciseName)
        assertEquals(1_000L, saved.startedAt)
        assertEquals(360_000L, saved.exerciseMs)
        fun firstDetail(): String {
            listedNames() // 목록을 다시 그린다
            return view<RecyclerView>(R.id.recordList).getChildAt(0)?.findViewById<TextView>(R.id.recordDetail)?.text?.toString().orEmpty()
        }
        idleUntil { firstDetail().startsWith("4세트 × 8회 · 62.5kg") }
        assertTrue(firstDetail(), firstDetail().startsWith("4세트 × 8회 · 62.5kg"))
    }

    @Test
    fun 무게를_비우면_맨몸으로() {
        insert(record("벤치프레스", startedAt = 1_000L).copy(weightKg = 60.0))
        openRecord()
        tapFirst()
        val dialog = latestDialog()
        editText(dialog, R.id.editWeightInput).setText("")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(null, only().weightKg)
    }

    @Test
    fun 잘못된_값이면_창을_닫지_않고_저장하지_않는다() {
        insert(record("벤치프레스", startedAt = 1_000L))
        openRecord()
        tapFirst()
        val dialog = latestDialog()
        editText(dialog, R.id.editSetsInput).setText("0")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(dialog.isShowing)
        assertEquals("1~99 사이로 입력해 주세요", editText(dialog, R.id.editSetsInput).error.toString())

        editText(dialog, R.id.editSetsInput).setText("3")
        editText(dialog, R.id.editWeightInput).setText("900")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertTrue(dialog.isShowing)
        assertNotNull(editText(dialog, R.id.editWeightInput).error)
        assertEquals(3, only().sets)
        assertEquals(null, only().weightKg)
    }

    @Test
    fun 유산소는_분을_고친다_그대로_두면_초까지_유지() {
        insert(record("달리기", startedAt = 1_000L, category = ExerciseCategory.CARDIO).copy(sets = 1, reps = 0, exerciseMs = 30 * 60_000L + 12_000))
        openRecord()
        tapFirst()
        var dialog = latestDialog()
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.editStrengthRow)!!.visibility)
        assertEquals(View.GONE, dialog.findViewById<View>(R.id.editWeightRow)!!.visibility)
        assertEquals("30", editText(dialog, R.id.editMinutesInput).text.toString())
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(30 * 60_000L + 12_000, only().exerciseMs)

        tapFirst()
        dialog = latestDialog()
        editText(dialog, R.id.editMinutesInput).setText("45")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(45 * 60_000L, only().exerciseMs)
    }

    @Test
    fun 고치기_창의_지우기는_지우기_확인으로() {
        insert(record("벤치프레스", startedAt = 1_000L))
        openRecord()
        tapFirst()
        latestDialog().getButton(AlertDialog.BUTTON_NEUTRAL).performClick()
        idle()
        val confirm = latestDialog()
        assertEquals("이 운동 기록을 지울까요?", confirm.findViewById<TextView>(androidx.appcompat.R.id.alertTitle)!!.text.toString())
        confirm.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idleUntil { runBlocking { db.workoutRecordDao().getByDate(owner, today) }.isEmpty() }
        assertTrue(runBlocking { db.workoutRecordDao().getByDate(owner, today) }.isEmpty())
    }

    @Test
    fun 지난_날짜_기록도_고칠_수_있다() {
        insert(record("렛풀다운", startedAt = 1_000L, date = "2026-11-30", category = ExerciseCategory.BACK))
        openPastDate("2026-11-30")
        tapFirst()
        val dialog = latestDialog()
        editText(dialog, R.id.editRepsInput).setText("12")
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).performClick()
        idle()
        assertEquals(12, only("2026-11-30").reps)
        assertEquals("2026-11-30", only("2026-11-30").date)
    }

    @Test
    fun 다른_계정의_기록은_고치지_않는다() {
        val other = OwnerId.of("other@example.com")
        val id = runBlocking { db.workoutRecordDao().insert(record("벤치프레스", startedAt = 1_000L, ownerId = other)) }
        assertEquals(0, runBlocking { db.workoutRecordDao().updateAmount(owner, id, 9, 9, 99.0, 1L) })
        assertEquals(3, runBlocking { db.workoutRecordDao().getByDate(other, today) }.single().sets)
    }

    // ---------- 지난 날짜 (Calendar 탭에서) — 사진은 보기만 ----------

    private fun openPastDate(date: String) {
        activity.supportFragmentManager.beginTransaction()
            .replace(R.id.fragment_view, RecordFragment.newInstance(date))
            .commitNow()
        idle()
    }

    @Test
    fun 지난날짜는_그날_기록을_보여주고_사진은_보기만() {
        insert(record("렛풀다운", startedAt = 1_000L, date = "2026-11-30", category = ExerciseCategory.BACK))

        openPastDate("2026-11-30")

        assertEquals("2026.11.30 오운완", view<TextView>(R.id.recordTitle).text.toString())
        assertEquals(listOf("렛풀다운"), listedNames())
        assertEquals(View.GONE, view<View>(R.id.cameraCircle).visibility)
        assertEquals("이날은 사진이 없어요", view<TextView>(R.id.placeholderTitle).text.toString())
        assertTrue(!view<View>(R.id.photoCard).isClickable)
    }

    @Test
    fun 지난날짜에_기록이_없으면_운동목록_버튼없이_안내만() {
        openPastDate("2026-11-30")

        assertEquals("이날은 운동 기록이 없어요", view<TextView>(R.id.emptyMessage).text.toString())
        assertEquals(View.GONE, view<View>(R.id.goExerciseListButton).visibility)
    }

    @Test
    fun 지난날짜에서는_사진을_바꿀수_없다() {
        openPastDate("2026-11-30")

        (currentFragment() as RecordFragment).onPhotoPicked(pickedImage())
        idle()

        assertTrue(runBlocking { db.dailyPhotoDao().get(owner, "2026-11-30") } == null)
    }

    // ---------- 표시 형식 ----------

    @Test
    fun 시간표시_형식() {
        assertEquals("06:00", RecordAdapter.formatDuration(360_000))
        assertEquals("00:45", RecordAdapter.formatDuration(45_999))
        assertEquals("1:05:00", RecordAdapter.formatDuration(3_900_000))
        val cal = Calendar.getInstance(TimeZone.getDefault()).apply { clear(); set(2026, Calendar.DECEMBER, 1, 19, 30) }
        assertEquals("12/01 19:30", RecordAdapter.formatWhen(cal.timeInMillis))
        assertEquals("2026.12.01 (화)", RecordFragment.prettyDateWithWeekday("2026-12-01"))
    }
}
