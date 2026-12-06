package com.example.myapplication01.ui.activity

import android.content.Context
import android.content.Intent
import android.os.Looper
import android.widget.EditText
import android.widget.RadioButton
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.profile.BodyProfiles
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.android.controller.ActivityController
import org.robolectric.annotation.Config

/** 정보 입력 · 수정 화면: 신체 정보를 암호화된 DB 에서 읽고 DB 에 저장 (DB 버전 8) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProfileSetupBodyTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private var controller: ActivityController<ProfileSetupActivity>? = null
    private val activity get() = controller!!.get()
    private val email = "tester@example.com"
    private val prefs get() = context.getSharedPreferences("user_prefs", Context.MODE_PRIVATE)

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

    private fun launch(intent: Intent) {
        controller = Robolectric.buildActivity(ProfileSetupActivity::class.java, intent).setup()
        shadowOf(Looper.getMainLooper()).idle()
    }

    private fun input(id: Int) = activity.findViewById<EditText>(id)
    private fun plainKeys() = prefs.all.keys.filter { k -> listOf("_age", "_height_cm", "_weight_kg", "_sex").any { k.endsWith(it) } }

    @Test
    fun 처음_입력하면_DB_에_저장하고_메인으로() {
        launch(Intent(context, ProfileSetupActivity::class.java))
        input(R.id.ageInput).setText("30")
        input(R.id.heightInput).setText("175")
        input(R.id.weightInput).setText("70.5")
        activity.findViewById<RadioButton>(R.id.femaleRadio).isChecked = true

        activity.findViewById<android.view.View>(R.id.saveButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        val row = runBlocking { db.bodyProfileDao().get(OwnerId.of(email)) }!!
        assertEquals(30, row.age)
        assertEquals(70.5f, row.weightKg, 0f)
        assertEquals(Sex.FEMALE, row.sex)
        assertTrue(PreferenceManager.isProfileCompleted(context))
        assertEquals(emptyList<String>(), plainKeys())
        assertEquals(MainActivity::class.java.name, shadowOf(activity).nextStartedActivity.component?.className)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 잘못된_값이면_저장하지_않는다() {
        launch(Intent(context, ProfileSetupActivity::class.java))
        input(R.id.ageInput).setText("30")
        input(R.id.heightInput).setText("175")
        input(R.id.weightInput).setText("0")
        activity.findViewById<RadioButton>(R.id.maleRadio).isChecked = true

        activity.findViewById<android.view.View>(R.id.saveButton).performClick()

        assertEquals(null, runBlocking { db.bodyProfileDao().get(OwnerId.of(email)) })
        assertFalse(PreferenceManager.isProfileCompleted(context))
        assertFalse(activity.isFinishing)
    }

    @Test
    fun 정보_수정은_DB_값으로_채우고_고치면_덮어쓴다() {
        runBlocking { BodyProfiles.save(context, 30, 175f, 70f, Sex.FEMALE) }
        launch(ProfileSetupActivity.editIntent(context))

        assertEquals("30", input(R.id.ageInput).text.toString())
        assertEquals("175", input(R.id.heightInput).text.toString())
        assertEquals("70", input(R.id.weightInput).text.toString())
        assertTrue(activity.findViewById<RadioButton>(R.id.femaleRadio).isChecked)

        input(R.id.weightInput).setText("68.5")
        activity.findViewById<android.view.View>(R.id.saveButton).performClick()
        shadowOf(Looper.getMainLooper()).idle()

        assertEquals(68.5f, runBlocking { BodyProfiles.get(context) }!!.weightKg, 0f)
        assertTrue(activity.isFinishing)
    }

    @Test
    fun 옛_버전_평문_값은_정보_수정을_열면_DB_로_옮겨_채운다() {
        PreferenceManager.saveLegacyProfileForTesting(context, 41, 160.5f, 55f, Sex.FEMALE)
        launch(ProfileSetupActivity.editIntent(context))

        assertEquals("41", input(R.id.ageInput).text.toString())
        assertEquals("160.5", input(R.id.heightInput).text.toString())
        assertEquals(emptyList<String>(), plainKeys())
        assertEquals(41, runBlocking { db.bodyProfileDao().get(OwnerId.of(email)) }!!.age)
    }
}
