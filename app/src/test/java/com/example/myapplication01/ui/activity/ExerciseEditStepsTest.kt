package com.example.myapplication01.ui.activity

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.os.Looper
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.ExerciseStepEntity
import com.example.myapplication01.data.photo.ExercisePhotoStore
import com.example.myapplication01.data.photo.FakeCipher
import com.example.myapplication01.data.photo.PhotoImages
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
import org.robolectric.shadows.ShadowToast
import java.io.File

/** 운동 추가 · 고치기: 운동 방법 사진 3장 · 설명, 주의할 점, 영상 링크 (2차 3단계) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ExerciseEditStepsTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var photoDir: File
    private lateinit var photos: ExercisePhotoStore
    private var controller: ActivityController<ExerciseEditActivity>? = null
    private val activity get() = controller!!.get()

    private val email = "tester@example.com"
    private val owner get() = OwnerId.of(email)

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        photoDir = File(context.cacheDir, "edit-steps-test").apply { deleteRecursively(); mkdirs() }
        photos = ExercisePhotoStore(photoDir, FakeCipher())
        ExercisePhotoStore.setInstanceForTesting(photos)
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        ExercisePhotoStore.setInstanceForTesting(null)
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
        photoDir.deleteRecursively()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)

    private fun launchAdd() {
        controller = Robolectric.buildActivity(ExerciseEditActivity::class.java, ExerciseEditActivity.newIntent(context)).setup()
        idle()
    }

    private fun launchEdit(id: Long) {
        controller = Robolectric.buildActivity(ExerciseEditActivity::class.java, ExerciseEditActivity.editIntent(context, id)).setup()
        idle()
    }

    /** 단계 칸 (0부터) */
    private fun step(index: Int): View = view(listOf(R.id.step1, R.id.step2, R.id.step3)[index])
    private fun stepText(index: Int) = step(index).findViewById<EditText>(R.id.stepDescription)
    private fun removePhoto(index: Int) = step(index).findViewById<TextView>(R.id.removePhoto)

    /** 사진 선택기에서 고른 사진처럼 content Uri 로 등록 */
    private fun pickedImage(name: String = "1"): Uri {
        val file = File(context.cacheDir, "picked-$name.jpg")
        file.writeBytes(PhotoImages.toJpeg(Bitmap.createBitmap(60, 40, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLUE) }))
        val uri = Uri.parse("content://media/picked/$name")
        shadowOf(context.contentResolver).registerInputStreamSupplier(uri) { java.io.FileInputStream(file) }
        return uri
    }

    private fun fillBasics(name: String = "레그프레스") {
        view<EditText>(R.id.nameInput).setText(name)
        view<View>(R.id.categoryLeg).performClick()
    }

    private fun save() {
        view<Button>(R.id.saveButton).performClick()
        idle()
    }

    private fun saved(name: String = "레그프레스") =
        runBlocking { db.exerciseDao().observeVisible(owner).first().single { it.name == name } }

    private fun stepsOf(id: Long) = runBlocking { db.exerciseStepDao().getSteps(id) }

    @Test
    fun 단계_칸은_3개이고_번호가_붙어있다() {
        launchAdd()

        assertEquals(listOf("1단계", "2단계", "3단계"), (0..2).map { step(it).findViewById<TextView>(R.id.stepLabel).text.toString() })
        assertTrue((0..2).all { removePhoto(it).visibility == View.GONE })
    }

    @Test
    fun 사진과_설명_주의할점_영상링크를_넣고_저장하면_모두_저장된다() {
        launchAdd()
        fillBasics()
        activity.onStepPhotoPicked(0, pickedImage())
        idle()
        stepText(0).setText("  등을 대고 앉아요 ")
        stepText(1).setText("발판을 밀어요") // 사진 없이 설명만
        view<EditText>(R.id.cautionInput).setText("무릎을 잠그지 않기\n천천히")
        view<EditText>(R.id.videoInput).setText("youtu.be/leg")
        assertEquals(View.VISIBLE, removePhoto(0).visibility)

        save()

        val e = saved()
        assertEquals("무릎을 잠그지 않기\n천천히", e.caution)
        assertEquals("https://youtu.be/leg", e.videoUrl)
        val steps = stepsOf(e.id)
        assertEquals(listOf(1, 2), steps.map { it.stepNo }) // 빈 3단계는 저장 안 함
        assertEquals("등을 대고 앉아요", steps[0].description)
        assertEquals(ExercisePhotoStore.relativePath(owner, e.id, 1), steps[0].photoPath)
        assertNotNull(photos.load(steps[0].photoPath!!)) // 암호화 저장된 사진을 다시 열 수 있음
        assertNull(steps[1].photoPath)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 사진만_넣은_단계도_저장된다() {
        launchAdd()
        fillBasics()
        activity.onStepPhotoPicked(2, pickedImage())
        idle()

        save()

        val steps = stepsOf(saved().id)
        assertEquals(1, steps.size)
        assertEquals(3, steps[0].stepNo)
        assertEquals("", steps[0].description)
    }

    @Test
    fun 잘못된_영상링크는_저장하지_않는다() {
        launchAdd()
        fillBasics()
        view<EditText>(R.id.videoInput).setText("intent://evil")

        save()

        assertEquals("http:// 또는 https:// 로 시작하는 영상 주소를 넣어 주세요", view<EditText>(R.id.videoInput).error?.toString())
        assertTrue(runBlocking { db.exerciseDao().observeVisible(owner).first() }.none { it.name == "레그프레스" })
        assertFalse(activity.isFinishing)
    }

    @Test
    fun 방법을_하나도_넣지_않아도_저장된다() {
        launchAdd()
        fillBasics()

        save()

        val e = saved()
        assertTrue(stepsOf(e.id).isEmpty())
        assertNull(e.caution)
        assertNull(e.videoUrl)
    }

    // ---------- 고치기 ----------

    private fun existing(): Long {
        val id = runBlocking {
            db.exerciseDao().insert(
                ExerciseEntity(
                    ownerId = owner, name = "레그프레스", category = ExerciseCategory.LEG, description = "하체 머신",
                    caution = "천천히", videoUrl = "https://youtu.be/leg",
                )
            )
        }
        val path = photos.save(Bitmap.createBitmap(30, 30, Bitmap.Config.ARGB_8888), owner, id, 1)
        runBlocking {
            db.exerciseStepDao().insertAll(
                listOf(
                    ExerciseStepEntity(exerciseId = id, stepNo = 1, photoPath = path, description = "앉아요"),
                    ExerciseStepEntity(exerciseId = id, stepNo = 2, description = "밀어요"),
                )
            )
        }
        return id
    }

    @Test
    fun 고치기_화면은_저장된_내용을_채워서_보여준다() {
        val id = existing()

        launchEdit(id)

        assertEquals("운동 고치기", activity.title.toString())
        assertEquals("저장", view<Button>(R.id.saveButton).text.toString())
        assertEquals("레그프레스", view<EditText>(R.id.nameInput).text.toString())
        assertEquals(R.id.categoryLeg, activity.findViewById<android.widget.RadioGroup>(R.id.categoryGroup).checkedRadioButtonId)
        assertEquals("하체 머신", view<EditText>(R.id.descriptionInput).text.toString())
        assertEquals("천천히", view<EditText>(R.id.cautionInput).text.toString())
        assertEquals("https://youtu.be/leg", view<EditText>(R.id.videoInput).text.toString())
        assertEquals("앉아요", stepText(0).text.toString())
        assertEquals("밀어요", stepText(1).text.toString())
        assertEquals(View.VISIBLE, removePhoto(0).visibility)
        assertEquals(View.GONE, removePhoto(1).visibility)
    }

    @Test
    fun 고쳐서_저장하면_같은_운동이_바뀐다_자기이름은_중복아님() {
        val id = existing()
        launchEdit(id)
        view<EditText>(R.id.cautionInput).setText("무릎 조심")
        stepText(1).setText("끝까지 밀어요")

        save()

        val e = runBlocking { db.exerciseDao().getById(id) }!!
        assertEquals("레그프레스", e.name)
        assertEquals("무릎 조심", e.caution)
        assertEquals(listOf("앉아요", "끝까지 밀어요"), stepsOf(id).map { it.description })
        assertEquals(1, runBlocking { db.exerciseDao().observeVisible(owner).first() }.count { it.ownerId == owner })
        assertEquals("'레그프레스' 운동을 고쳤어요", ShadowToast.getTextOfLatestToast())
    }

    @Test
    fun 사진을_빼고_저장하면_파일도_지워진다() {
        val id = existing()
        val oldPath = stepsOf(id)[0].photoPath!!
        launchEdit(id)

        removePhoto(0).performClick()
        idle()
        assertEquals(View.GONE, removePhoto(0).visibility)
        save()

        assertNull(stepsOf(id)[0].photoPath)
        assertEquals("앉아요", stepsOf(id)[0].description)
        assertFalse(File(photoDir, oldPath).exists())
    }

    @Test
    fun 사진을_바꾸면_새사진으로() {
        val id = existing()
        launchEdit(id)

        activity.onStepPhotoPicked(0, pickedImage("new"))
        idle()
        save()

        val loaded = photos.load(stepsOf(id)[0].photoPath!!)
        assertEquals(60, loaded!!.width) // 새로 고른 사진 (60 × 40)
    }

    @Test
    fun 기본운동이나_다른계정_운동은_고칠수없다() {
        val defaultId = runBlocking { db.exerciseDao().observeVisible(owner).first().first { it.ownerId == null }.id }

        launchEdit(defaultId)

        assertTrue(activity.isFinishing)
        assertEquals("운동을 찾을 수 없어요", ShadowToast.getTextOfLatestToast())
    }
}
