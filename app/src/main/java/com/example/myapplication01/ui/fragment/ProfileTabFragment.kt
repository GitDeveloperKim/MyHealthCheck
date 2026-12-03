package com.example.myapplication01.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Toast
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.data.load.Recommendation
import com.example.myapplication01.data.load.Recommender
import com.example.myapplication01.data.load.TrainingLoad
import com.example.myapplication01.databinding.FragmentProfileTabBinding
import com.example.myapplication01.ui.body.BodyRegions
import com.example.myapplication01.ui.body.TrainerMessages
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 프로필의 My Profile 탭 (MainFragment 의 첫 페이지).
 * - 전신 앞 · 뒤 그림에 부하 색칠, 그림을 누르면 색 켜기 / 끄기
 * - 부하 요약 · 오늘의 추천
 * - 권장 섭취량 · 운동 kcal 요약, 신체 정보 (이름 · 이메일 · 정보 수정은 오른쪽 위 메뉴)
 */
class ProfileTabFragment : Fragment() {

    private lateinit var binding: FragmentProfileTabBinding

    override fun onCreateView(
        inflater: LayoutInflater,
        container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentProfileTabBinding.inflate(inflater, container, false)
        binding.backImageView.side = BodyRegions.Side.BACK

        // 부위 색 덧칠 켜기 / 끄기 (계정별로 기억)
        // 앞모습 · 뒷모습 그림을 누르면 부위 색 켜기 / 끄기
        showBodyColors(PreferenceManager.isBodyColorsOn(requireContext()))
        val toggle = View.OnClickListener {
            val on = !PreferenceManager.isBodyColorsOn(requireContext())
            PreferenceManager.setBodyColorsOn(requireContext(), on)
            showBodyColors(on)
            Toast.makeText(
                requireContext(),
                if (on) R.string.body_colors_turned_on else R.string.body_colors_turned_off,
                Toast.LENGTH_SHORT,
            ).show()
        }
        binding.mainImageView.setOnClickListener(toggle)
        binding.backImageView.setOnClickListener(toggle)

        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        observeTraining()
        observeEnergy()
    }

    /**
     * 오늘 권장 섭취량 · 운동으로 쓴 kcal (README 2차 기획 E-1 · E-2).
     * 운동 기록 · 식단이 바뀌면 다시 계산하고, 정보 수정에서 돌아오면(화면에 다시 들어올 때) 몸무게 등을 다시 읽는다.
     */
    private fun observeEnergy() {
        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        val db = AppDatabase.getInstance(context)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val today = AppClock.today()
                val from = RecordDates.plusDays(today, -(EnergyCalculator.ACTIVITY_WINDOW_DAYS - 1))
                combine(
                    db.workoutRecordDao().observeByDate(ownerId, today),
                    db.workoutRecordDao().observeDatesBetween(ownerId, from, today),
                    db.mealDao().observeDay(ownerId, today),
                ) { records, dates, meals -> Triple(records, dates, meals) }
                    .collect { (records, dates, meals) ->
                        showEnergy(PreferenceManager.getBody(context), records, EnergyCalculator.activeDays(dates, today), meals)
                    }
            }
        }
    }

    private fun showEnergy(
        body: EnergyCalculator.Body?,
        records: List<WorkoutRecordEntity>,
        activeDays: Int,
        meals: List<MealWithItems>,
    ) {
        if (body == null) {
            binding.intakeValue.text = getString(R.string.energy_unknown)
            binding.burnedValue.text = getString(R.string.energy_unknown)
            binding.intakeSub.visibility = View.GONE
            binding.burnedSub.visibility = View.GONE
            binding.energyNote.text = getString(R.string.energy_need_profile)
            return
        }
        val recommended = EnergyCalculator.recommendedIntake(body, activeDays)
        binding.intakeValue.text = getString(R.string.energy_about, DietFragment.formatKcal(recommended))
        binding.intakeSub.visibility = View.VISIBLE
        binding.intakeSub.text = if (meals.isEmpty()) {
            getString(R.string.energy_ate_none)
        } else {
            val ate = meals.sumOf { it.kcal }
            getString(R.string.energy_ate, DietFragment.formatKcal(ate), (ate * 100.0 / recommended).roundToInt())
        }

        binding.burnedValue.text = getString(R.string.energy_about, DietFragment.formatKcal(EnergyCalculator.burnedKcal(records, body.weightKg)))
        binding.burnedSub.visibility = View.VISIBLE
        binding.burnedSub.text = if (records.isEmpty()) getString(R.string.energy_no_workout) else workoutSummary(records)
        binding.energyNote.text = getString(
            R.string.energy_note, activeDays, String.format(Locale.US, "%.3f", EnergyCalculator.activityFactor(activeDays)).trimEnd('0'),
        )
    }

    /** "벤치프레스 · 스쿼트 24분" (운동이 3개 이상이면 "벤치프레스 · 스쿼트 외 1개 40분") */
    private fun workoutSummary(records: List<WorkoutRecordEntity>): String {
        val names = records.map { it.exerciseName }.distinct()
        val shown = names.take(2).joinToString(" · ")
        val label = if (names.size > 2) getString(R.string.energy_workout_more, shown, names.size - 2) else shown
        val totalMs = records.sumOf { it.exerciseMs }
        val minutes = (totalMs / 60_000.0).roundToInt()
        val time = if (minutes < 1) getString(R.string.energy_under_minute) else getString(R.string.energy_minutes, minutes)
        return getString(R.string.energy_workout, label, time)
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
                    val trainedToday = byCategory.filterValues { today in it }.keys
                    val recommendation = Recommender.recommend(
                        streaks = streaks,
                        lastTrained = lastTrained.associate { it.category to it.lastDate },
                        trainedToday = trainedToday,
                        exercises = exercises,
                        random = Recommender.dailyRandom(ownerId, today),
                    )
                    Triple(streaks, trainedToday, recommendation)
                }.collect { (streaks, trainedToday, recommendation) -> showTraining(streaks, trainedToday, recommendation) }
            }
        }
    }

    /** 그림 덧칠 켜기 / 끄기. 범례는 항상 보이고, 꺼져 있으면 흐리게 */
    private fun showBodyColors(on: Boolean) {
        val description = if (on) R.string.body_colors_on_description else R.string.body_colors_off_description
        binding.mainImageView.colorsEnabled = on
        binding.backImageView.colorsEnabled = on
        binding.mainImageView.contentDescription = getString(description, getString(R.string.body_front))
        binding.backImageView.contentDescription = getString(description, getString(R.string.body_back))
        binding.loadLegend.alpha = if (on) 1f else LEGEND_OFF_ALPHA
    }

    private fun showTraining(streaks: Map<ExerciseCategory, Int>, trainedToday: Set<ExerciseCategory>, recommendation: Recommendation) {
        val levels = TrainingLoad.levels(streaks)
        listOf(binding.mainImageView, binding.backImageView).forEach {
            it.loads = levels
            it.trainedToday = trainedToday // 부하 색이 없는 부위만 연하게
        }
        val loadText = TrainerMessages.loadSummary(streaks) ?: getString(R.string.load_summary_none)
        binding.loadSummary.text = listOfNotNull(loadText, TrainerMessages.todaySummary(trainedToday)).joinToString("\n")
        binding.recommendText.text = TrainerMessages.recommendation(recommendation)
    }

    override fun onResume() {
        super.onResume()
        showProfile()
    }

    /**
     * 신체 정보를 화면에 표시한다. 이름 · 이메일 · 정보 수정은 오른쪽 위 메뉴(⋮)에 있다 (MainActivity).
     * 정보 수정에서 돌아오면 onResume 에서 다시 표시된다.
     */
    private fun showProfile() {
        val ctx = requireContext()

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
        // 성별에 맞는 전신 그림 앞 · 뒤 (여성이면 여성 그림, 그 외는 기본 남성 그림) + 부하 표시 영역
        binding.mainImageView.sex = sex
        binding.backImageView.sex = sex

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

    companion object {
        /** 부하 계산에 볼 기간 (연속 운동일을 이만큼까지 센다) */
        private const val LOAD_LOOKBACK_DAYS = 14
        /** 부위 색을 껐을 때 범례 투명도 */
        const val LEGEND_OFF_ALPHA = 0.35f
    }
}
