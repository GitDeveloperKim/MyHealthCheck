package com.example.myapplication01.ui.fragment

import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import com.example.myapplication01.R
import com.example.myapplication01.databinding.FragmentMainBinding
import com.example.myapplication01.ui.activity.ProfileSetupActivity
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import com.google.android.material.tabs.TabLayout
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.load.Recommendation
import com.example.myapplication01.data.load.Recommender
import com.example.myapplication01.data.load.TrainingLoad
import com.example.myapplication01.ui.body.TrainerMessages
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

// TODO: Rename parameter arguments, choose names that match
// the fragment initialization parameters, e.g. ARG_ITEM_NUMBER
private const val ARG_PARAM1 = "param1"
private const val ARG_PARAM2 = "param2"

/**
 * A simple [Fragment] subclass.
 * Use the [MainFragment.newInstance] factory method to
 * create an instance of this fragment.
 */
class MainFragment : Fragment() {
    // TODO: Rename and change types of parameters
    private var param1: String? = null
    private var param2: String? = null
    lateinit var binding: FragmentMainBinding
    /** 선택한 탭 (0 My Profile, 1 Graph, 2 calendar). 기록 화면에 갔다가 뒤로 돌아와도 유지 */
    private var selectedTab = TAB_PROFILE

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        arguments?.let {
            param1 = it.getString(ARG_PARAM1)
            param2 = it.getString(ARG_PARAM2)
        }
        savedInstanceState?.let { selectedTab = it.getInt(STATE_TAB, TAB_PROFILE) }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_TAB, selectedTab)
    }

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentMainBinding.inflate(inflater, container, false)

        // 정보 수정: 입력 화면을 수정 모드로 열고, 돌아오면 onResume 에서 다시 표시된다.
        binding.editProfileButton.setOnClickListener {
            startActivity(ProfileSetupActivity.editIntent(requireContext()))
        }


        var view = binding.root
        return view
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        // 탭: My Profile / Graph / calendar
        binding.tabs.getTabAt(selectedTab)?.select()
        showTab(selectedTab)
        binding.tabs.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                selectedTab = tab.position
                showTab(tab.position)
            }

            override fun onTabUnselected(tab: TabLayout.Tab) = Unit
            override fun onTabReselected(tab: TabLayout.Tab) = Unit
        })
        observeTraining()
    }

    /**
     * 부하 표시 + 오늘의 추천 (README 기획안 5장).
     * 운동 기록 · 운동 목록이 바뀌면(운동 완료, 운동 추가) 다시 계산한다.
     */
    private fun observeTraining() {
        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        val db = AppDatabase.getInstance(context)
        val records = db.workoutRecordDao()
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 화면에 들어올 때마다 오늘을 다시 정한다 (자정이 지나면 어제 기록이 부하로 바뀜)
                val today = AppClock.today()
                combine(
                    records.observeTrainedDaysSince(ownerId, RecordDates.plusDays(today, -LOAD_LOOKBACK_DAYS)),
                    records.observeLastTrained(ownerId),
                    db.exerciseDao().observeVisible(ownerId),
                ) { trainedDays, lastTrained, exercises ->
                    val byCategory = trainedDays.groupBy({ it.category }, { it.date }).mapValues { it.value.toSet() }
                    val streaks = TrainingLoad.streaks(byCategory, today)
                    val recommendation = Recommender.recommend(
                        streaks = streaks,
                        lastTrained = lastTrained.associate { it.category to it.lastDate },
                        trainedToday = byCategory.filterValues { today in it }.keys,
                        exercises = exercises,
                        random = Recommender.dailyRandom(ownerId, today),
                    )
                    streaks to recommendation
                }.collect { (streaks, recommendation) -> showTraining(streaks, recommendation) }
            }
        }
    }

    private fun showTraining(streaks: Map<ExerciseCategory, Int>, recommendation: Recommendation) {
        binding.mainImageView.loads = TrainingLoad.levels(streaks)
        binding.loadSummary.text = TrainerMessages.loadSummary(streaks) ?: getString(R.string.load_summary_none)
        binding.recommendText.text = TrainerMessages.recommendation(recommendation)
    }

    override fun onResume() {
        super.onResume()
        showProfile()
    }

    /** 탭에 맞는 내용만 보여준다. Graph / Calendar 탭은 처음 열 때 GraphFragment / CalendarFragment 를 붙인다 */
    private fun showTab(position: Int) {
        binding.profileContent.visibility = if (position == TAB_PROFILE) View.VISIBLE else View.GONE
        binding.graphContent.visibility = if (position == TAB_GRAPH) View.VISIBLE else View.GONE
        binding.calendarContainer.visibility = if (position == TAB_CALENDAR) View.VISIBLE else View.GONE
        if (position == TAB_GRAPH && childFragmentManager.findFragmentById(R.id.graphContent) == null) {
            childFragmentManager.beginTransaction()
                .replace(R.id.graphContent, GraphFragment())
                .commitNow()
        }
        if (position == TAB_CALENDAR && childFragmentManager.findFragmentById(R.id.calendarContainer) == null) {
            childFragmentManager.beginTransaction()
                .replace(R.id.calendarContainer, CalendarFragment())
                .commitNow()
        }
    }

    /** 로그인 시 저장한 계정 정보 + 처음 입력한 신체 정보를 화면에 표시한다. */
    private fun showProfile() {
        val ctx = requireContext()

        binding.userName.text = PreferenceManager.getName(ctx) ?: getString(R.string.profile_unknown_name)
        binding.userEmail.text = PreferenceManager.getEmail(ctx).orEmpty()

        if (!PreferenceManager.isProfileCompleted(ctx)) {
            val notSet = getString(R.string.profile_not_set)
            binding.userSexAge.text = notSet
            binding.userHeight.text = notSet
            binding.userWeight.text = notSet
            binding.userBMI.text = notSet
            return
        }

        val heightCm = PreferenceManager.getHeightCm(ctx)
        val weightKg = PreferenceManager.getWeightKg(ctx)
        val sex = PreferenceManager.getSex(ctx)
        val sexLabel = when (sex) {
            Sex.MALE -> getString(R.string.profile_male)
            Sex.FEMALE -> getString(R.string.profile_female)
            null -> getString(R.string.profile_not_set)
        }
        // 성별에 맞는 일러스트 (여성이면 운동복 입은 여성, 그 외는 기본 남성 이미지) + 부하 표시 영역
        binding.mainImageView.sex = sex

        binding.userSexAge.text = getString(R.string.profile_sex_age, sexLabel, PreferenceManager.getAge(ctx))
        binding.userHeight.text = getString(R.string.profile_height_value, heightCm)
        binding.userWeight.text = getString(R.string.profile_weight_value, weightKg)

        val heightM = heightCm / 100f
        binding.userBMI.text = if (heightM > 0f) {
            getString(R.string.profile_bmi_value, weightKg / (heightM * heightM))
        } else {
            getString(R.string.profile_not_set)
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()

    }

    companion object {
        const val TAB_PROFILE = 0
        const val TAB_GRAPH = 1
        const val TAB_CALENDAR = 2
        private const val STATE_TAB = "selected_tab"
        /** 부하 계산에 볼 기간 (연속 운동일을 이만큼까지 센다) */
        private const val LOAD_LOOKBACK_DAYS = 14

        /**
         * Use this factory method to create a new instance of
         * this fragment using the provided parameters.
         *
         * @param param1 Parameter 1.
         * @param param2 Parameter 2.
         * @return A new instance of fragment MainFragment.
         */
        // TODO: Rename and change types and number of parameters
        @JvmStatic
        fun newInstance(param1: String, param2: String) =
            MainFragment().apply {
                arguments = Bundle().apply {
                    putString(ARG_PARAM1, param1)
                    putString(ARG_PARAM2, param2)
                }
            }
    }
}