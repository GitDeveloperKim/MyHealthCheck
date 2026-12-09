package com.example.myapplication01.ui.fragment

import com.example.myapplication01.ui.calendar.DisplayDates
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
import androidx.recyclerview.widget.GridLayoutManager
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.databinding.FragmentCalendarBinding
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.activity.PanoramaActivity
import com.example.myapplication01.ui.activity.PlanActivity
import com.example.myapplication01.ui.adapter.CalendarDayAdapter
import com.example.myapplication01.ui.calendar.MonthCalendar
import com.example.myapplication01.ui.calendar.YearMonth
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 프로필의 Calendar 탭 (README 기획안 4장).
 * - 월별 달력에 운동 기록이 있는 날(주황 점) · 식단을 기록한 날(초록 점) · 운동 계획이 있는 날(보라 점)을 표시한다.
 * - 오늘을 누르면 기록 화면(오늘, 사진 추가 가능), 지난 날짜를 누르면 그날의 기록 (운동 기록 고치기 · 지우기, 식단 카드 → 그날 식단 고치기).
 * - 오늘 이후 날짜를 누르면 운동 계획 화면 (할 운동 넣기 · 그날 알림). 계획은 [PLAN_MONTHS_AHEAD] 달 뒤까지.
 * - 오른쪽 아래 [파노라마 보기]: 그동안의 오운완 사진을 슬라이드쇼로.
 */
class CalendarFragment : Fragment() {

    private var binding: FragmentCalendarBinding? = null
    private val adapter = CalendarDayAdapter(::onDateClick)

    /** 지금 보고 있는 달. 화면이 다시 만들어져도(다른 탭 갔다 오기) 유지 */
    private var shownMonth: YearMonth? = null
    private var monthJob: Job? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        savedInstanceState?.getString(STATE_MONTH)?.let { shownMonth = YearMonth.of("$it-01") }
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentCalendarBinding.inflate(inflater, container, false)
        binding = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        addWeekdayHeader(b.weekdayRow)
        b.dayGrid.layoutManager = GridLayoutManager(requireContext(), 7)
        b.dayGrid.adapter = adapter
        b.prevMonthButton.setOnClickListener { showMonth(currentMonth().plusMonths(-1)) }
        b.nextMonthButton.setOnClickListener { showMonth(currentMonth().plusMonths(1)) }
        b.panoramaButton.setOnClickListener { openPanorama() }
        showMonth(shownMonth ?: thisMonth())
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        shownMonth?.let { outState.putString(STATE_MONTH, "%04d-%02d".format(it.year, it.month)) }
    }

    override fun onDestroyView() {
        binding?.dayGrid?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun thisMonth(): YearMonth = YearMonth.of(AppClock.today())

    private fun currentMonth(): YearMonth = shownMonth ?: thisMonth()

    /** 넘길 수 있는 마지막 달 */
    private fun lastMonth(): YearMonth = thisMonth().plusMonths(PLAN_MONTHS_AHEAD)

    /** 달을 바꾸고, 그 달의 운동한 날 · 식단 기록한 날을 DB 에서 지켜본다 (운동 완료 · 식단 입력이 바로 반영) */
    private fun showMonth(month: YearMonth) {
        // 계획을 짤 수 있는 달(오늘부터 PLAN_MONTHS_AHEAD 달 뒤)까지만 넘긴다
        val target = minOf(month, lastMonth())
        shownMonth = target
        val b = binding ?: return
        b.monthTitle.text = target.title()
        b.nextMonthButton.isEnabled = target < lastMonth()
        val cells = MonthCalendar.cells(target)
        adapter.submit(cells, emptySet(), AppClock.today())
        b.monthSummary.text = getString(R.string.calendar_month_summary, 0, 0)

        val ownerId = OwnerId.current(requireContext()) ?: return
        val db = AppDatabase.getInstance(requireContext())
        monthJob?.cancel()
        monthJob = viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(
                    db.workoutRecordDao().observeDatesBetween(ownerId, target.firstDate, target.lastDate),
                    db.mealDao().observeDatesBetween(ownerId, target.firstDate, target.lastDate),
                    db.workoutPlanDao().observeDatesBetween(ownerId, target.firstDate, target.lastDate),
                ) { workout, diet, plan -> Triple(workout, diet, plan) }
                    .collect { (workout, diet, allPlans) ->
                        val today = AppClock.today()
                        val plans = allPlans.filter { it > today } // 지난 계획은 표시하지 않는다
                        adapter.submit(cells, workout.toSet(), today, diet.toSet(), plans.toSet())
                        binding?.monthSummary?.text = if (plans.isEmpty()) {
                            getString(R.string.calendar_month_summary, workout.size, diet.size)
                        } else {
                            getString(R.string.calendar_month_summary_plan, workout.size, diet.size, plans.size)
                        }
                    }
            }
        }
    }

    private fun onDateClick(date: String) {
        val today = AppClock.today()
        if (date > today) {
            startActivity(PlanActivity.newIntent(requireContext(), date))
            return
        }
        val main = activity as? MainActivity ?: return
        if (date == today) main.showRecord() else main.showRecordOf(date)
    }

    private fun openPanorama() {
        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            val count = withContext(AppDispatchers.io) {
                AppDatabase.getInstance(context).dailyPhotoDao().count(ownerId)
            }
            if (count == 0) {
                Toast.makeText(context, R.string.calendar_no_photos, Toast.LENGTH_SHORT).show()
            } else {
                startActivity(PanoramaActivity.newIntent(context))
            }
        }
    }

    /** 일 월 화 수 목 금 토 (일요일 빨강, 토요일 파랑) */
    private fun addWeekdayHeader(row: LinearLayout) {
        row.removeAllViews()
        DisplayDates.shortWeekdays().forEachIndexed { i, label ->
            row.addView(TextView(row.context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 13f
                setTextColor(
                    ContextCompat.getColor(
                        context,
                        when (i) {
                            0 -> R.color.calendar_sunday
                            6 -> R.color.calendar_saturday
                            else -> R.color.record_sub_text
                        }
                    )
                )
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        }
    }

    companion object {
        private const val STATE_MONTH = "shown_month"

        /** 계획을 짤 수 있는 달: 이번 달 + 몇 달 뒤까지 */
        const val PLAN_MONTHS_AHEAD = 6
    }
}
