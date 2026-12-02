package com.example.myapplication01.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.databinding.FragmentMainBinding
import com.google.android.material.tabs.TabLayoutMediator

/**
 * 프로필 화면: 위쪽 탭 My Profile / Graph / calendar + 좌우로 밀어서 넘기는 페이지 (README 2차 기획 B).
 * 탭을 눌러도, 페이지를 밀어도 넘어간다.
 * 고른 탭은 기록 화면(지난 날짜 보기)에 갔다가 뒤로 돌아와도 · 화면을 돌려도 유지된다.
 */
class MainFragment : Fragment() {

    private var _binding: FragmentMainBinding? = null
    private val binding get() = _binding!!

    /** 지금 보고 있는 탭 (0 My Profile, 1 Graph, 2 calendar) */
    var selectedTab = TAB_PROFILE
        private set

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedTab = position
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { selectedTab = it.getInt(STATE_TAB, TAB_PROFILE) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedTab)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentMainBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val pager = binding.mainPager
        // 화면(View)이 새로 만들어질 때마다 어댑터도 새로: 뷰 생명주기에 묶어야 뒤로 돌아왔을 때 오류가 나지 않는다
        pager.adapter = MainTabsAdapter(this)
        // 3장뿐이라 모두 미리 만들어 둔다 → 넘길 때 끊김 없음
        pager.offscreenPageLimit = TAB_COUNT - 1
        pager.registerOnPageChangeCallback(pageCallback)
        TabLayoutMediator(binding.tabs, pager) { tab, position ->
            tab.text = getString(TAB_TITLES[position])
        }.attach()
        pager.setCurrentItem(selectedTab, false)
    }

    /** 다른 화면에서 특정 탭으로 넘길 때 (예: 테스트, 나중에 알림에서 열기) */
    fun selectTab(position: Int, smooth: Boolean = true) {
        binding.mainPager.setCurrentItem(position, smooth)
    }

    override fun onDestroyView() {
        binding.mainPager.unregisterOnPageChangeCallback(pageCallback)
        binding.mainPager.adapter = null
        _binding = null
        super.onDestroyView()
    }

    /** 페이지: My Profile / Graph / calendar. 자식 FragmentManager + 뷰 생명주기 사용 */
    private class MainTabsAdapter(fragment: Fragment) :
        FragmentStateAdapter(fragment.childFragmentManager, fragment.viewLifecycleOwner.lifecycle) {
        override fun getItemCount() = TAB_COUNT
        override fun createFragment(position: Int): Fragment = when (position) {
            TAB_GRAPH -> GraphFragment()
            TAB_CALENDAR -> CalendarFragment()
            else -> ProfileTabFragment()
        }
    }

    companion object {
        const val TAB_PROFILE = 0
        const val TAB_GRAPH = 1
        const val TAB_CALENDAR = 2
        const val TAB_COUNT = 3
        private val TAB_TITLES = intArrayOf(R.string.tab_profile, R.string.tab_graph, R.string.tab_calendar)
        private const val STATE_TAB = "selected_tab"
    }
}
