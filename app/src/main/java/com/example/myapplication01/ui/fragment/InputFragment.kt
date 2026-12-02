package com.example.myapplication01.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.viewpager2.adapter.FragmentStateAdapter
import androidx.viewpager2.widget.ViewPager2
import com.example.myapplication01.R
import com.example.myapplication01.databinding.FragmentInputBinding
import com.google.android.material.tabs.TabLayoutMediator

/**
 * 아래 탭 "입력하기": 위쪽 탭 Health(운동 목록) | Diet(식단) + 좌우로 밀어서 넘기는 페이지 (README 2차 기획 C · D).
 * 고른 탭은 화면을 돌려도 유지되고, 아래 탭으로 다른 화면에 갔다 오면 Health 부터.
 */
class InputFragment : Fragment() {

    private var _binding: FragmentInputBinding? = null
    private val binding get() = _binding!!

    /** 지금 보고 있는 탭 (0 Health, 1 Diet) */
    var selectedTab = TAB_HEALTH
        private set

    private val pageCallback = object : ViewPager2.OnPageChangeCallback() {
        override fun onPageSelected(position: Int) {
            selectedTab = position
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { selectedTab = it.getInt(STATE_TAB, TAB_HEALTH) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedTab)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentInputBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val pager = binding.inputPager
        pager.adapter = InputTabsAdapter(this)
        pager.offscreenPageLimit = TAB_COUNT - 1 // 2장 모두 미리 만들어 둔다
        pager.registerOnPageChangeCallback(pageCallback)
        TabLayoutMediator(binding.inputTabs, pager) { tab, position ->
            tab.text = getString(TAB_TITLES[position])
        }.attach()
        pager.setCurrentItem(selectedTab, false)
    }

    override fun onDestroyView() {
        binding.inputPager.unregisterOnPageChangeCallback(pageCallback)
        binding.inputPager.adapter = null
        _binding = null
        super.onDestroyView()
    }

    /** 페이지: Health(운동 목록) / Diet(식단). 자식 FragmentManager + 뷰 생명주기 사용 */
    private class InputTabsAdapter(fragment: Fragment) :
        FragmentStateAdapter(fragment.childFragmentManager, fragment.viewLifecycleOwner.lifecycle) {
        override fun getItemCount() = TAB_COUNT
        override fun createFragment(position: Int): Fragment = when (position) {
            TAB_DIET -> DietFragment()
            else -> HealthFragment()
        }
    }

    companion object {
        const val TAB_HEALTH = 0
        const val TAB_DIET = 1
        const val TAB_COUNT = 2
        private val TAB_TITLES = intArrayOf(R.string.tab_health, R.string.tab_diet)
        private const val STATE_TAB = "selected_tab"
    }
}
