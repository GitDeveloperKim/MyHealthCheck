package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import com.example.myapplication01.ui.graph.WorkoutMetric
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.CategorySetsRow
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.databinding.FragmentGraphBinding
import com.example.myapplication01.ui.CategoryStyle
import com.example.myapplication01.ui.graph.CategoryChartData
import com.example.myapplication01.ui.graph.DietChartData
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

/**
 * 프로필의 Graph 탭 (README 기획안 3장 · 2차 기획 E-3). 위에 운동 그래프, 아래에 식단 그래프를 두고 기간(7일 / 30일)은 함께 쓴다.
 * 두 그래프는 x축 칸이 같아(ChartAxis) 같은 날짜가 위아래로 맞는다.
 * - 운동: 최근 7일(하루씩) / 30일(달력 주별로 묶어서) 부위별 곡선 그래프. y축은 [세트 수 | 볼륨 | 시간] 중 고른다 ([WorkoutMetric]).
 *   (벤치프레스 60kg × 10회 × 3세트 = 가슴 3세트 · 볼륨 1,800kg)
 * - 식단: 날짜별 섭취 kcal 막대. 입력 안 한 끼니는 권장량으로 채워 흐리게 · 점선으로 구분, 권장 섭취량 점선, 운동 소모(선택).
 * 운동 완료 · 식단 입력으로 기록이 바뀌면 바로 반영된다.
 */
class GraphFragment : Fragment() {

    private var binding: FragmentGraphBinding? = null
    private var days = 7
    private var showBurned = false
    private var metric = WorkoutMetric.SETS
    private var hidden: Set<ExerciseCategory> = emptySet()
    private var workoutJob: Job? = null
    private var dietJob: Job? = null
    private var lastData: CategoryChartData? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { state ->
            days = state.getInt(STATE_DAYS, 7)
            showBurned = state.getBoolean(STATE_BURNED, false)
            metric = state.getString(STATE_METRIC)?.let { name -> WorkoutMetric.values().firstOrNull { it.name == name } } ?: WorkoutMetric.SETS
            hidden = state.getStringArray(STATE_HIDDEN).orEmpty().mapNotNull { name ->
                ExerciseCategory.values().firstOrNull { it.name == name }
            }.toSet()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_DAYS, days)
        outState.putBoolean(STATE_BURNED, showBurned)
        outState.putString(STATE_METRIC, metric.name)
        outState.putStringArray(STATE_HIDDEN, hidden.map { it.name }.toTypedArray())
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentGraphBinding.inflate(inflater, container, false)
        binding = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.chart.hiddenCategories = hidden
        b.rangeGroup.check(if (days == 30) R.id.range30 else R.id.range7)
        b.rangeGroup.setOnCheckedChangeListener { _, checkedId ->
            days = if (checkedId == R.id.range30) 30 else 7
            observe()
        }
        b.metricGroup.check(
            when (metric) {
                WorkoutMetric.SETS -> R.id.metricSets
                WorkoutMetric.VOLUME -> R.id.metricVolume
                WorkoutMetric.MINUTES -> R.id.metricMinutes
            }
        )
        b.metricGroup.setOnCheckedChangeListener { _, checkedId ->
            metric = when (checkedId) {
                R.id.metricVolume -> WorkoutMetric.VOLUME
                R.id.metricMinutes -> WorkoutMetric.MINUTES
                else -> WorkoutMetric.SETS
            }
            observeWorkout()
        }
        b.legendBurned.setOnClickListener {
            showBurned = !showBurned
            bindBurnedLegend()
            Toast.makeText(requireContext(), if (showBurned) R.string.graph_diet_burned_on else R.string.graph_diet_burned_off, Toast.LENGTH_SHORT).show()
        }
        bindBurnedLegend()
        observe()
    }

    private fun bindBurnedLegend() {
        val b = binding ?: return
        b.dietChart.showBurned = showBurned
        b.legendBurned.alpha = if (showBurned) 1f else LEGEND_OFF_ALPHA
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    /** 고른 기간으로 두 그래프의 DB 를 지켜본다 */
    private fun observe() {
        val b = binding ?: return
        val end = AppClock.today()
        b.periodLabel.text = getString(R.string.graph_period, RecordDates.shortLabel(RecordDates.plusDays(end, -(days - 1))), RecordDates.shortLabel(end))
        observeWorkout()
        observeDiet()
    }

    /** 식단: 기간 안 식사 · 운동한 날(활동 계수, 6일 전부터) · 운동 기록 · 처음 기록한 날을 함께 지켜본다 */
    private fun observeDiet() {
        val b = binding ?: return
        val end = AppClock.today()
        val start = RecordDates.plusDays(end, -(days - 1))
        b.dietRangeLabel.text = getString(if (isWeekly) R.string.graph_diet_range_label_weekly else R.string.graph_diet_range_label)
        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        val db = AppDatabase.getInstance(context)
        dietJob?.cancel()
        dietJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                val body = BodyProfiles.body(context) // 정보 수정에서 돌아오면 다시 읽음
                val activityFrom = RecordDates.plusDays(start, -(EnergyCalculator.ACTIVITY_WINDOW_DAYS - 1))
                combine(
                    db.mealDao().observeRange(ownerId, start, end),
                    db.workoutRecordDao().observeDatesBetween(ownerId, activityFrom, end),
                    db.workoutRecordDao().observeBetween(ownerId, start, end),
                ) { meals, workoutDates, records ->
                    // 처음 기록한 날: 식사가 바뀌면 위 기간 조회가 다시 오므로 그때 같이 읽는다
                    val firstDate = db.mealDao().getFirstDate(ownerId)
                    DietChartData.build(end, days, isWeekly, meals, workoutDates, records, body, firstDate)
                }.collect { showDiet(it, body != null) }
            }
        }
    }

    private fun showDiet(data: DietChartData, hasBody: Boolean) {
        val b = binding ?: return
        b.dietChart.data = data
        b.dietEmpty.visibility = if (data.isEmpty) View.VISIBLE else View.GONE
        val lines = mutableListOf(
            data.recordedDayAverage?.let { getString(R.string.graph_diet_average, DietFragment.formatKcal(it)) }
                ?: getString(R.string.graph_diet_no_record)
        )
        if (data.filledMeals > 0) lines += getString(R.string.graph_diet_filled, data.filledMeals)
        b.dietSummary.text = lines.joinToString("\n")
        b.dietNote.setText(if (hasBody) R.string.graph_diet_note else R.string.graph_diet_need_profile)
        b.dietChart.contentDescription = data.dates.indices.joinToString(", ") { i ->
            "${data.label(i)} ${data.actual[i]}kcal" + if (data.filled[i] > 0) " " + getString(R.string.graph_diet_cd_filled, data.filled[i]) else ""
        }
    }

    /** 운동: 기간(오늘 포함 최근 days 일)의 기록을 DB 에서 지켜보고, 고른 y축(세트 수 · 볼륨 · 시간)으로 묶는다 */
    private fun observeWorkout() {
        val b = binding ?: return
        val end = AppClock.today()
        val start = RecordDates.plusDays(end, -(days - 1))
        val metric = metric
        b.graphTitle.setText(
            when (metric) {
                WorkoutMetric.SETS -> R.string.graph_title
                WorkoutMetric.VOLUME -> R.string.graph_title_volume
                WorkoutMetric.MINUTES -> R.string.graph_title_minutes
            }
        )
        b.rangeLabel.text = getString(
            when (metric) {
                WorkoutMetric.SETS -> if (isWeekly) R.string.graph_range_label_weekly else R.string.graph_range_label
                WorkoutMetric.VOLUME -> if (isWeekly) R.string.graph_range_label_volume_weekly else R.string.graph_range_label_volume
                WorkoutMetric.MINUTES -> if (isWeekly) R.string.graph_range_label_minutes_weekly else R.string.graph_range_label_minutes
            }
        )
        b.metricNote.visibility = if (metric == WorkoutMetric.SETS) View.GONE else View.VISIBLE
        if (metric == WorkoutMetric.VOLUME) b.metricNote.setText(R.string.graph_note_volume)
        if (metric == WorkoutMetric.MINUTES) b.metricNote.setText(R.string.graph_note_minutes)
        b.emptyChart.setText(if (metric == WorkoutMetric.VOLUME) R.string.graph_empty_volume else R.string.graph_empty)
        show(chartData(emptyList(), end))

        val ownerId = OwnerId.current(requireContext()) ?: return
        val dao = AppDatabase.getInstance(requireContext()).workoutRecordDao()
        workoutJob?.cancel()
        workoutJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.observeBetween(ownerId, start, end).collect { records ->
                    show(chartData(metric.rows(records), end))
                }
            }
        }
    }

    /** 30일 보기는 달력 주(월~일)로 묶고, 7일 보기는 하루씩 */
    private val isWeekly: Boolean get() = days == 30

    private fun chartData(rows: List<CategorySetsRow>, end: String): CategoryChartData =
        if (isWeekly) CategoryChartData.buildWeekly(rows, end, days, metric) else CategoryChartData.build(rows, end, days, metric)

    private fun show(data: CategoryChartData) {
        val b = binding ?: return
        lastData = data
        b.chart.data = data
        val unit = when (data.metric) {
            WorkoutMetric.SETS -> getString(R.string.graph_unit_sets)
            WorkoutMetric.VOLUME -> "kg"
            WorkoutMetric.MINUTES -> getString(R.string.graph_unit_minutes)
        }
        b.chart.contentDescription = data.series.keys.joinToString(", ") { "${it.label(requireContext())} ${data.total(it)}$unit" }
        b.emptyChart.visibility = if (data.isEmpty) View.VISIBLE else View.GONE
        buildLegend(data)
    }

    /** 범례: ● 가슴 9 — 누르면 그 부위 선을 숨기거나 다시 보여준다 */
    private fun buildLegend(data: CategoryChartData) {
        val legend = binding?.legend ?: return
        legend.removeAllViews()
        data.series.keys.forEach { category ->
            val color = ContextCompat.getColor(legend.context, CategoryStyle.color(category))
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                val size = (10 * resources.displayMetrics.density).toInt()
                setSize(size, size)
            }
            legend.addView(TextView(legend.context).apply {
                tag = category
                text = getString(R.string.graph_legend_item, category.label(requireContext()), data.metric.format(data.total(category)))
                textSize = 13f
                gravity = Gravity.CENTER
                compoundDrawablePadding = (4 * resources.displayMetrics.density).toInt()
                setCompoundDrawablesWithIntrinsicBounds(dot, null, null, null)
                alpha = if (category in hidden) 0.35f else 1f
                setOnClickListener { toggle(category) }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    private fun toggle(category: ExerciseCategory) {
        hidden = if (category in hidden) hidden - category else hidden + category
        binding?.chart?.hiddenCategories = hidden
        lastData?.let(::buildLegend)
    }

    companion object {
        private const val STATE_DAYS = "days"
        private const val STATE_HIDDEN = "hidden"
        private const val STATE_BURNED = "show_burned"
        private const val STATE_METRIC = "metric"
        private const val LEGEND_OFF_ALPHA = 0.35f
    }
}
