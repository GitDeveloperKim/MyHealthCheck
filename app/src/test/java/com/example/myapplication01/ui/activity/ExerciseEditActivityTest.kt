package com.example.myapplication01.ui.activity

import android.content.Context
import android.os.Looper
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.RadioButton
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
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
import org.robolectric.shadows.ShadowToast

/** 운동 직접 추가 화면: 입력 확인, 저장, 중복 막기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExerciseEditActivityTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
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
        PreferenceManager.saveUser(context, email = email, name = "테스터", photoUrl = null)
    }

    @After
    fun tearDown() {
        controller?.pause()?.stop()?.destroy()
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun launch() {
        controller = Robolectric.buildActivity(ExerciseEditActivity::class.java, ExerciseEditActivity.newIntent(context)).setup()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private val name get() = activity.findViewById<EditText>(R.id.nameInput)
    private val description get() = activity.findViewById<EditText>(R.id.descriptionInput)
    private fun category(id: Int) = activity.findViewById<RadioButton>(id)
    private fun save() {
        activity.findViewById<Button>(R.id.saveButton).performClick()
        idle()
    }

    private fun myExercises(): List<ExerciseEntity> =
        runBlocking { db.exerciseDao().observeVisible(owner).first() }.filter { it.ownerId == owner }

    @Test
    fun 화면_제목과_처음_미리보기() {
        launch()

        assertEquals("운동 추가", activity.title.toString())
        assertEquals("부위를 고르면 그 부위 그림이 운동 목록에 쓰여요", activity.findViewById<TextView>(R.id.previewText).text.toString())
    }

    @Test
    fun 부위를_고르면_그_부위_그림을_미리_보여준다() {
        launch()

        category(R.id.categoryLeg).performClick()

        assertEquals("다리 운동 그림으로 표시돼요", activity.findViewById<TextView>(R.id.previewText).text.toString())
        assertEquals(R.drawable.ic_muscle_quadriceps_64, shadowOf(activity.findViewById<ImageView>(R.id.previewImage).drawable).createdFromResId)
    }

    @Test
    fun 이름과_부위를_넣으면_내_운동으로_저장되고_목록으로_돌아간다() {
        launch()
        name.setText("  레그프레스 ")
        category(R.id.categoryLeg).performClick()
        description.setText("하체 머신 운동")

        save()

        val saved = myExercises().single()
        assertEquals("레그프레스", saved.name)
        assertEquals(ExerciseCategory.LEG, saved.category)
        assertEquals("하체 머신 운동", saved.description)
        assertEquals("ic_muscle_quadriceps_64", saved.imageResName)
        assertFalse(saved.isDeleted)
        assertEquals("'레그프레스' 운동을 추가했어요", ShadowToast.getTextOfLatestToast())
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 설명을_비우면_부위운동으로_채운다() {
        launch()
        name.setText("크런치 변형")
        category(R.id.categoryAbs).performClick()

        save()

        assertEquals("배운동", myExercises().single().description)
    }

    @Test
    fun 이름이_비면_오류를_표시하고_저장하지_않는다() {
        launch()
        name.setText("   ")
        category(R.id.categoryChest).performClick()

        save()

        assertEquals("운동 이름을 입력해 주세요", name.error?.toString())
        assertTrue(myExercises().isEmpty())
        assertFalse(activity.isFinishing)
    }

    @Test
    fun 부위를_고르지_않으면_저장하지_않는다() {
        launch()
        name.setText("레그프레스")

        save()

        assertEquals("운동 부위를 골라 주세요", ShadowToast.getTextOfLatestToast())
        assertTrue(myExercises().isEmpty())
    }

    @Test
    fun 이름은_20자까지만_입력된다() {
        launch()

        name.setText("가".repeat(25))

        assertEquals(ExerciseEditActivity.MAX_NAME, name.text.length)
    }

    @Test
    fun 기본운동과_같은_이름이면_추가하지_않는다_띄어쓰기_대소문자_무시() {
        launch()
        name.setText("스 쿼 트")
        category(R.id.categoryLeg).performClick()

        save()

        assertEquals("이미 목록에 있는 운동이에요", name.error?.toString())
        assertTrue(myExercises().isEmpty())
        assertTrue(activity.findViewById<Button>(R.id.saveButton).isEnabled)
    }

    @Test
    fun 내가_추가한_운동과_같은_이름도_막는다() {
        runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "Leg Press", category = ExerciseCategory.LEG)) }
        launch()
        name.setText("leg press")
        category(R.id.categoryLeg).performClick()

        save()

        assertEquals("이미 목록에 있는 운동이에요", name.error?.toString())
        assertEquals(1, myExercises().size)
    }

    @Test
    fun 다른사용자가_추가한_같은이름은_상관없다() {
        runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = "someone-else", name = "레그프레스", category = ExerciseCategory.LEG)) }
        launch()
        name.setText("레그프레스")
        category(R.id.categoryLeg).performClick()

        save()

        assertEquals(1, myExercises().size)
    }

    @Test
    fun 지웠던_운동과_같은_이름은_다시_추가할수있다() {
        val id = runBlocking { db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "레그프레스", category = ExerciseCategory.LEG)) }
        runBlocking { db.exerciseDao().markDeleted(id) }
        launch()
        name.setText("레그프레스")
        category(R.id.categoryLeg).performClick()

        save()

        assertEquals(1, myExercises().size)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 로그인정보가_없으면_저장하지_않는다() {
        PreferenceManager.clear(context)
        launch()
        name.setText("레그프레스")
        category(R.id.categoryLeg).performClick()

        save()

        assertEquals("로그인 정보가 없어 운동을 추가할 수 없어요", ShadowToast.getTextOfLatestToast())
        assertNull(runBlocking { db.exerciseDao().observeVisible(null).first() }.firstOrNull { it.name == "레그프레스" })
    }

    @Test
    fun 같은운동_판단은_공백과_대소문자를_무시한다() {
        assertEquals(ExerciseEditActivity.normalize("Leg Press"), ExerciseEditActivity.normalize(" leg  press "))
        assertEquals("스쿼트", ExerciseEditActivity.normalize("스 쿼트"))
    }

    // ---------- 유산소 · 운동 강도 MET (DB 버전 7) ----------

    private val met get() = activity.findViewById<EditText>(R.id.metInput)

    @Test
    fun MET_칸에_비교표와_부위_기본값이_보인다() {
        launch()
        assertEquals(
            "비교: 걷기 3.5 · 배 운동 3.8 · 근력 운동 5 · 실내 자전거 7 · 달리기 8 · 줄넘기 11\n소모 kcal = MET × 몸무게 × 시간. 숫자가 클수록 힘든 운동이에요",
            activity.findViewById<TextView>(R.id.metCompare).text.toString(),
        )
        assertEquals("비우면 5", met.hint.toString())
        category(R.id.categoryCardio).performClick()
        assertEquals("비우면 7", met.hint.toString())
        category(R.id.categoryAbs).performClick()
        assertEquals("비우면 3.8", met.hint.toString())
    }

    @Test
    fun 유산소_운동을_MET_과_함께_추가한다() {
        launch()
        name.setText("수영")
        category(R.id.categoryCardio).performClick()
        met.setText("6")
        save()

        val e = myExercises().single()
        assertEquals(ExerciseCategory.CARDIO, e.category)
        assertEquals(6.0, e.met!!, 0.0)
        assertEquals("ic_cardio_64", e.imageResName)
    }

    @Test
    fun MET_을_비우면_부위_기본값_잘못되면_저장하지_않는다() {
        launch()
        name.setText("케이블 플라이")
        category(R.id.categoryChest).performClick()
        met.setText("25")
        save()
        assertTrue(myExercises().isEmpty())
        assertEquals("MET 은 1~20 사이로 넣거나 비워 두세요", met.error.toString())

        met.setText("")
        save()
        assertNull(myExercises().single().met)
    }

    @Test
    fun 고치기에서_저장된_MET_을_채운다() {
        val id = runBlocking {
            db.exerciseDao().insert(ExerciseEntity(ownerId = owner, name = "로잉머신", category = ExerciseCategory.CARDIO, met = 7.5))
        }
        controller = Robolectric.buildActivity(ExerciseEditActivity::class.java, ExerciseEditActivity.editIntent(context, id)).setup()
        idle()

        assertTrue(category(R.id.categoryCardio).isChecked)
        assertEquals("7.5", met.text.toString())
    }
}
