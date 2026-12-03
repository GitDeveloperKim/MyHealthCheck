package com.example.myapplication01.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication01.R
import com.example.myapplication01.databinding.CalendarDayItemBinding

/**
 * 달력 날짜 칸 (7칸 = 1주).
 * - 운동 기록이 있는 날: 아래 주황 점, 식단을 기록한 날: 초록 점 (둘 다면 나란히)
 * - 오늘: 둥근 테두리
 * - 오늘 이후: 흐리게, 누를 수 없음
 */
class CalendarDayAdapter(
    private val onDateClick: (String) -> Unit,
) : RecyclerView.Adapter<CalendarDayAdapter.ViewHolder>() {

    /** 칸마다 yyyy-MM-dd, 그 달이 아닌 칸은 null */
    private var cells: List<String?> = emptyList()
    private var workoutDates: Set<String> = emptySet()
    private var dietDates: Set<String> = emptySet()
    private var today: String = ""

    fun submit(cells: List<String?>, workoutDates: Set<String>, today: String, dietDates: Set<String> = emptySet()) {
        this.cells = cells
        this.workoutDates = workoutDates
        this.dietDates = dietDates
        this.today = today
        notifyDataSetChanged()
    }

    override fun getItemCount(): Int = cells.size

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(CalendarDayItemBinding.inflate(LayoutInflater.from(parent.context), parent, false))

    override fun onBindViewHolder(holder: ViewHolder, position: Int) =
        holder.bind(cells[position], position % 7)

    inner class ViewHolder(private val binding: CalendarDayItemBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(date: String?, dayOfWeek: Int) {
            val context = binding.root.context
            if (date == null) {
                binding.dayNumber.text = ""
                binding.dayNumber.background = null
                binding.dayDot.visibility = View.GONE
                binding.dietDot.visibility = View.GONE
                binding.root.contentDescription = null // 재사용된 칸에 이전 날짜가 남지 않게
                // setOnClickListener 는 null 이어도 칸을 다시 누를 수 있게 만들므로 먼저 부르고 끈다
                binding.root.setOnClickListener(null)
                binding.root.isClickable = false
                return
            }
            val isFuture = date > today
            binding.dayNumber.text = date.substring(8).trimStart('0')
            binding.dayNumber.setTextColor(
                ContextCompat.getColor(
                    context,
                    when {
                        isFuture -> R.color.calendar_disabled
                        dayOfWeek == 0 -> R.color.calendar_sunday
                        dayOfWeek == 6 -> R.color.calendar_saturday
                        else -> android.R.color.black
                    }
                )
            )
            binding.dayNumber.setBackgroundResource(if (date == today) R.drawable.bg_calendar_today else 0)
            binding.dayDot.visibility = if (date in workoutDates) View.VISIBLE else View.GONE
            binding.dietDot.visibility = if (date in dietDates) View.VISIBLE else View.GONE
            binding.root.contentDescription = date
            if (isFuture) {
                // setOnClickListener 는 null 이어도 칸을 다시 누를 수 있게 만들므로 먼저 부르고 끈다
                binding.root.setOnClickListener(null)
                binding.root.isClickable = false
            } else {
                binding.root.setOnClickListener { onDateClick(date) }
            }
        }
    }
}
