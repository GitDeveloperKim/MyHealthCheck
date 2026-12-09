package com.example.myapplication01.ui.fragment

import kotlinx.coroutines.runBlocking
import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.os.Looper
import android.view.View
import android.widget.TextView
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.tabs.TabLayout
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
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

/** 2차 2단계: 아래 탭 "입력하기" = Health(운동 목록) | Diet(식단) 탭 + 좌우 슬라이드 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class InputFragmentTest {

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
        go(R.id.nav_input)
    }

    @After
    fun tearDown() {
        controller.pause().stop().destroy()
        AppDispatchers.io = originalIo
        AppDatabase.setInstanceForTesting(null)
        db.close()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()
    private fun <T : View> view(id: Int): T = activity.findViewById(id)
    private val pager get() = view<ViewPager2>(R.id.inputPager)
    private val tabs get() = view<TabLayout>(R.id.inputTabs)
    private fun input() = activity.supportFragmentManager.findFragmentById(R.id.fragment_view) as InputFragment

    private fun go(itemId: Int) {
        activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId = itemId
        idle()
    }

    @Test
    fun 입력하기는_Health_Diet_두_탭이고_처음엔_Health_운동목록() {
        assertEquals(listOf("Health", "Diet"), (0 until tabs.tabCount).map { tabs.getTabAt(it)!!.text.toString() })
        assertEquals(InputFragment.TAB_HEALTH, pager.currentItem)
        assertTrue(pager.isUserInputEnabled) // 좌우로 밀기 가능
        // Health = 지금까지의 운동 목록 (+ 운동 추가 버튼)
        assertTrue(input().childFragmentManager.fragments.any { it is HealthFragment })
        assertEquals(View.VISIBLE, view<View>(R.id.addExerciseButton).visibility)
    }

    @Test
    fun 밀어서_Diet로_넘기면_식단화면과_위쪽탭이_따라간다() {
        pager.setCurrentItem(InputFragment.TAB_DIET, false) // 밀어서 넘긴 것과 같은 결과
        idle()

        assertEquals(InputFragment.TAB_DIET, tabs.selectedTabPosition)
        assertEquals(InputFragment.TAB_DIET, input().selectedTab)
        assertEquals("0 kcal", view<TextView>(R.id.dietTotal).text.toString()) // 아직 아무것도 안 먹은 오늘
    }

    @Test
    fun 위쪽_Diet_탭을_누르면_식단_페이지로() {
        tabs.getTabAt(InputFragment.TAB_DIET)!!.select()
        idle()

        assertEquals(InputFragment.TAB_DIET, pager.currentItem)
        assertTrue(input().childFragmentManager.fragments.any { it is DietFragment })
    }

    @Test
    fun 화면을_돌려도_보던_탭이_유지된다() {
        pager.setCurrentItem(InputFragment.TAB_DIET, false)
        idle()

        controller.recreate()
        idle()

        assertEquals(InputFragment.TAB_DIET, pager.currentItem)
        assertEquals(R.id.nav_input, activity.findViewById<BottomNavigationView>(R.id.bottomNav).selectedItemId)
    }

    @Test
    fun 다른_아래탭에_갔다_오면_Health부터() {
        pager.setCurrentItem(InputFragment.TAB_DIET, false)
        idle()

        go(R.id.nav_profile)
        go(R.id.nav_input)

        assertEquals(InputFragment.TAB_HEALTH, pager.currentItem)
    }
}
