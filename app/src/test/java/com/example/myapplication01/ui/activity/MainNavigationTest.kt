package com.example.myapplication01.ui.activity

import kotlinx.coroutines.runBlocking
import com.example.myapplication01.data.profile.BodyProfiles
import android.content.Context
import android.os.Looper
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.ui.fragment.CalendarFragment
import com.example.myapplication01.ui.fragment.GraphFragment
import com.example.myapplication01.ui.fragment.InputFragment
import com.example.myapplication01.ui.fragment.MainFragment
import com.example.myapplication01.ui.fragment.ProfileTabFragment
import com.example.myapplication01.ui.fragment.RecordFragment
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

/** 2차 1단계: 아래 탭(프로필 / 입력하기 / 기록 보기) + 프로필 탭 좌우 슬라이드 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class MainNavigationTest {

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
        idle()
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
    private val nav get() = view<BottomNavigationView>(R.id.bottomNav)
    private val pager get() = view<ViewPager2>(R.id.mainPager)
    private val tabs get() = view<TabLayout>(R.id.tabs)
    private fun currentFragment() = activity.supportFragmentManager.findFragmentById(R.id.fragment_view)
    private fun mainFragment() = currentFragment() as MainFragment

    private fun go(itemId: Int) {
        nav.selectedItemId = itemId
        idle()
    }

    // ---------- 아래 탭 ----------

    @Test
    fun 아래탭은_프로필_입력하기_기록보기이고_처음엔_프로필() {
        val titles = (0 until nav.menu.size()).map { nav.menu.getItem(it).title.toString() }

        assertEquals(listOf("프로필", "입력하기", "기록 보기"), titles)
        assertEquals(R.id.nav_profile, nav.selectedItemId)
        assertTrue(currentFragment() is MainFragment)
    }

    @Test
    fun 아래탭을_누르면_화면이_바뀐다() {
        go(R.id.nav_input)
        assertTrue(currentFragment() is InputFragment) // Health | Diet

        go(R.id.nav_records)
        assertTrue(currentFragment() is RecordFragment)

        go(R.id.nav_profile)
        assertTrue(currentFragment() is MainFragment)
    }

    @Test
    fun 지난날짜_기록을_보다가_지금탭을_다시_누르면_탭_첫화면으로() {
        activity.showRecordOf("2026-11-03")
        idle()
        assertTrue(currentFragment() is RecordFragment)

        go(R.id.nav_profile) // 이미 선택된 탭을 다시 누름

        assertTrue(currentFragment() is MainFragment)
        assertEquals(0, activity.supportFragmentManager.backStackEntryCount)
    }

    @Test
    fun 기록화면의_운동목록으로_버튼은_입력하기_탭으로() {
        go(R.id.nav_records)

        view<View>(R.id.goExerciseListButton).performClick()
        idle()

        assertEquals(R.id.nav_input, nav.selectedItemId)
        assertTrue(currentFragment() is InputFragment)
    }

    @Test
    fun 달력에서_오늘을_누르면_기록보기_탭으로() {
        activity.showRecord() // CalendarFragment 가 오늘을 누르면 부르는 것과 같음
        idle()

        assertEquals(R.id.nav_records, nav.selectedItemId)
        assertTrue(currentFragment() is RecordFragment)
    }

    // ---------- 프로필 탭 슬라이드 ----------

    @Test
    fun 프로필_탭은_세개이고_밀어서_넘길수있다() {
        assertEquals(listOf("My Profile", "Graph", "calendar"), (0 until tabs.tabCount).map { tabs.getTabAt(it)!!.text.toString() })
        assertEquals(MainFragment.TAB_COUNT, pager.adapter!!.itemCount)
        assertTrue(pager.isUserInputEnabled) // 손가락으로 밀기 가능
        assertEquals(ViewPager2.ORIENTATION_HORIZONTAL, pager.orientation)
        assertEquals(MainFragment.TAB_PROFILE, pager.currentItem)
    }

    @Test
    fun 페이지를_넘기면_위쪽_탭도_따라간다() {
        pager.setCurrentItem(MainFragment.TAB_CALENDAR, false) // 밀어서 넘긴 것과 같은 결과
        idle()

        assertEquals(MainFragment.TAB_CALENDAR, tabs.selectedTabPosition)
        assertEquals(MainFragment.TAB_CALENDAR, mainFragment().selectedTab)
    }

    @Test
    fun 위쪽_탭을_누르면_그_페이지로_넘어간다() {
        tabs.getTabAt(MainFragment.TAB_GRAPH)!!.select()
        idle()

        assertEquals(MainFragment.TAB_GRAPH, pager.currentItem)
    }

    @Test
    fun 세_페이지를_미리_만들어_둔다() {
        val pages = mainFragment().childFragmentManager.fragments

        assertTrue(pages.any { it is ProfileTabFragment })
        assertTrue(pages.any { it is GraphFragment })
        assertTrue(pages.any { it is CalendarFragment })
    }

    @Test
    fun 화면을_돌려도_보던_탭이_유지된다() {
        pager.setCurrentItem(MainFragment.TAB_GRAPH, false)
        idle()

        controller.recreate()
        idle()

        assertEquals(MainFragment.TAB_GRAPH, pager.currentItem)
        assertEquals(MainFragment.TAB_GRAPH, tabs.selectedTabPosition)
        assertEquals(R.id.nav_profile, nav.selectedItemId)
    }

    @Test
    fun 다른_아래탭에_갔다_오면_프로필_첫탭부터() {
        pager.setCurrentItem(MainFragment.TAB_CALENDAR, false)
        idle()

        go(R.id.nav_records)
        go(R.id.nav_profile)

        assertEquals(MainFragment.TAB_PROFILE, pager.currentItem)
    }
}
