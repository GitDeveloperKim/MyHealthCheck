package com.example.myapplication01.ui.activity

import kotlinx.coroutines.runBlocking
import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.os.Looper
import androidx.appcompat.view.menu.MenuBuilder
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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

/** 오른쪽 위 메뉴(⋮): 이름 · 이메일 / 정보 수정 / 로그아웃. 프로필 화면에는 이름 · 이메일 · 정보 수정 버튼이 없다 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MainMenuTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: AppDatabase
    private lateinit var originalIo: CoroutineDispatcher
    private lateinit var controller: ActivityController<MainActivity>
    private val activity get() = controller.get()

    @Before
    fun setUp() {
        db = AppDatabase.buildInMemory(context, synchronous = true)
        AppDatabase.setInstanceForTesting(db)
        originalIo = AppDispatchers.io
        AppDispatchers.io = Dispatchers.Unconfined
        PreferenceManager.saveUser(context, email = "tester@example.com", name = "테스터", photoUrl = null)
        runBlocking { BodyProfiles.save(context, age = 30, heightCm = 175f, weightKg = 70f, sex = Sex.MALE) }
        controller = Robolectric.buildActivity(MainActivity::class.java).setup()
        shadowOf(Looper.getMainLooper()).idle()
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    /** AppCompat 메뉴를 직접 만들어 연 것처럼 준비 */
    private fun openMenu(): MenuBuilder {
        val menu = MenuBuilder(activity)
        activity.onCreateOptionsMenu(menu)
        activity.onPrepareOptionsMenu(menu)
        return menu
    }

    @Test
    fun 메뉴_맨_위에_이름과_이메일_그_아래_정보수정과_로그아웃() {
        val menu = openMenu()

        val visible = (0 until menu.size()).map { menu.getItem(it) }.filter { it.isVisible }
        assertEquals(listOf("테스터", "tester@example.com", "정보 수정", "로그아웃"), visible.map { it.title.toString() })
        assertFalse(menu.findItem(R.id.action_account_name).isEnabled) // 누를 수 없는 표시용 줄
        assertFalse(menu.findItem(R.id.action_account_email).isEnabled)
        assertTrue(menu.findItem(R.id.action_edit_profile).isEnabled)
    }

    @Test
    fun 이름이_없으면_이름_없음() {
        PreferenceManager.saveUser(context, email = "tester@example.com", name = null, photoUrl = null)

        assertEquals("이름 없음", openMenu().findItem(R.id.action_account_name).title.toString())
    }

    @Test
    fun 정보수정을_누르면_정보_수정_화면이_열린다() {
        val menu = openMenu()

        assertTrue(activity.onOptionsItemSelected(menu.findItem(R.id.action_edit_profile)))

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(ProfileSetupActivity::class.java.name, started.component!!.className)
        assertEquals(ProfileSetupActivity.editIntent(context).extras?.keySet(), started.extras?.keySet())
    }

    @Test
    fun 프로필_화면에는_이름_이메일_정보수정_버튼_신체정보가_없고_BMI_한줄만_있다() {
        val texts = mutableListOf<String>()
        fun collect(v: android.view.View) {
            if (v is android.widget.TextView) texts += v.text.toString()
            if (v is android.view.ViewGroup) (0 until v.childCount).forEach { collect(v.getChildAt(it)) }
        }
        collect(activity.findViewById(R.id.profileContent))
        assertFalse(texts.contains("tester@example.com"))
        assertFalse(texts.contains("정보 수정"))
        assertFalse(texts.contains("내 신체 정보"))
        assertFalse(texts.any { it.startsWith("키:") || it.startsWith("몸무게:") })
        assertEquals("BMI 22.9 · 보통 (보통 18.5~22.9)", activity.findViewById<android.widget.TextView>(R.id.bmiNote).text.toString())
    }
}
