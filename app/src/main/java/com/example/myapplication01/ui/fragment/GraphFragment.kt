package com.example.myapplication01.ui.fragment

import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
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
import com.example.myapplication01.databinding.FragmentGraphBinding
import com.example.myapplication01.ui.CategoryStyle
import com.example.myapplication01.ui.graph.CategoryChartData
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * 프로필의 Graph 탭 (README 기획안 3장).
 * 최근 7일(하루씩) / 30일(달력 주별로 묶어서) 부위별 완료 세트 수를 곡선 그래프로 보여준다. (벤치프레스 3세트 완료 = 가슴 3회)
 * 운동 완료로 기록이 늘면 바로 반영된다.
 */
class GraphFragment : Fragment() {

    private var binding: FragmentGraphBinding? = null
    private var days = 7
    private var hidden: Set<ExerciseCategory> = emptySet()
    private var dataJob: Job? = null
    private var lastData: CategoryChartData? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.let { state ->
            days = state.getInt(STATE_DAYS, 7)
            hidden = state.getStringArray(STATE_HIDDEN).orEmpty().mapNotNull { name ->
                ExerciseCategory.values().firstOrNull { it.name == name }
            }.toSet()
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_DAYS, days)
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
        observe()
    }

    override fun onDestroyView() {
        binding = null
        super.onDestroyView()
    }

    /** 기간(오늘 포함 최근 days 일)의 부위별 세트 수를 DB 에서 지켜본다 */
    private fun observe() {
        val b = binding ?: return
        val end = AppClock.today()
        val start = RecordDates.plusDays(end, -(days - 1))
        b.rangeLabel.text = getString(
            if (isWeekly) R.string.graph_range_label_weekly else R.string.graph_range_label,
            RecordDates.shortLabel(start),
            RecordDates.shortLabel(end),
        )
        show(chartData(emptyList(), end))

        val ownerId = OwnerId.current(requireContext()) ?: return
        val dao = AppDatabase.getInstance(requireContext()).workoutRecordDao()
        dataJob?.cancel()
        dataJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.observeCategorySets(ownerId, start, end).collect { rows ->
                    show(chartData(rows, end))
                }
            }
        }
    }

    /** 30일 보기는 달력 주(월~일)로 묶고, 7일 보기는 하루씩 */
    private val isWeekly: Boolean get() = days == 30

    private fun chartData(rows: List<CategorySetsRow>, end: String): CategoryChartData =
        if (isWeekly) CategoryChartData.buildWeekly(rows, end, days) else CategoryChartData.build(rows, end, days)

    private fun show(data: CategoryChartData) {
        val b = binding ?: return
        lastData = data
        b.chart.data = data
        b.chart.contentDescription = ExerciseCategory.values()
            .joinToString(", ") { "${it.label} ${data.total(it)}세트" }
        b.emptyChart.visibility = if (data.isEmpty) View.VISIBLE else View.GONE
        buildLegend(data)
    }

    /** 범례: ● 가슴 9 — 누르면 그 부위 선을 숨기거나 다시 보여준다 */
    private fun buildLegend(data: CategoryChartData) {
        val legend = binding?.legend ?: return
        legend.removeAllViews()
        ExerciseCategory.values().forEach { category ->
            val color = ContextCompat.getColor(legend.context, CategoryStyle.color(category))
            val dot = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(color)
                val size = (10 * resources.displayMetrics.density).toInt()
                setSize(size, size)
            }
            legend.addView(TextView(legend.context).apply {
                tag = category
                text = getString(R.string.graph_legend_item, category.label, data.total(category))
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
    }
}
