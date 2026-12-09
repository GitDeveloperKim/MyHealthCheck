package com.example.myapplication01.ui.adapter

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.content.Context
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.ui.exercise.WorkoutInputs
import android.view.LayoutInflater
import android.view.ViewGroup
import androidx.core.content.ContextCompat
import androidx.core.view.ViewCompat
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication01.R
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.databinding.RecordItemBinding
import com.example.myapplication01.ui.CategoryStyle
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * 기록 화면의 운동 기록 목록 (운동한 시간 순서는 DB 조회에서 정해진다).
 * 한 줄을 누르면 [onClick] (고치기), 길게 누르면 [onLongClick] (지우기 확인).
 */
class RecordAdapter(
    private val onClick: (WorkoutRecordEntity) -> Unit = {},
    private val onLongClick: (WorkoutRecordEntity) -> Unit = {},
) : ListAdapter<WorkoutRecordEntity, RecordAdapter.ViewHolder>(Diff) {

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder =
        ViewHolder(RecordItemBinding.inflate(LayoutInflater.from(parent.context), parent, false)).also { holder ->
            holder.itemView.setOnClickListener {
                val position = holder.bindingAdapterPosition
                if (position != RecyclerView.NO_POSITION) onClick(getItem(position))
            }
            holder.itemView.setOnLongClickListener {
                val position = holder.bindingAdapterPosition
                if (position == RecyclerView.NO_POSITION) return@setOnLongClickListener false
                onLongClick(getItem(position))
                true
            }
        }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) = holder.bind(getItem(position))

    class ViewHolder(private val binding: RecordItemBinding) : RecyclerView.ViewHolder(binding.root) {
        fun bind(record: WorkoutRecordEntity) {
            val context = binding.root.context
            binding.recordIcon.setImageResource(CategoryStyle.icon(record.category))
            binding.recordName.text = DefaultExerciseGuides.displayName(binding.root.context, record.exerciseName)
            binding.recordCategory.text = record.category.label(context)
            ViewCompat.setBackgroundTintList(
                binding.recordCategory,
                ContextCompat.getColorStateList(context, CategoryStyle.color(record.category)),
            )
            binding.recordWhen.text = formatWhen(record.startedAt)
            binding.recordDetail.text = detail(context, record)
        }
    }

    private object Diff : DiffUtil.ItemCallback<WorkoutRecordEntity>() {
        override fun areItemsTheSame(old: WorkoutRecordEntity, new: WorkoutRecordEntity) = old.id == new.id
        override fun areContentsTheSame(old: WorkoutRecordEntity, new: WorkoutRecordEntity) = old == new
    }

    companion object {
        /**
         * 기록 한 줄: 근력 "3세트 × 10회 · 60kg · 운동 06:00 · 휴식 02:00" (맨몸이면 무게 없이),
         * 유산소 "유산소 · 운동 30:00"
         */
        fun detail(context: Context, record: WorkoutRecordEntity): String = when {
            record.category == ExerciseCategory.CARDIO ->
                context.getString(R.string.record_detail_cardio, formatDuration(record.exerciseMs))
            record.weightKg != null -> context.getString(
                R.string.record_detail_weight, record.sets, record.reps, WorkoutInputs.formatKg(record.weightKg),
                formatDuration(record.exerciseMs), formatDuration(record.restMs),
            )
            else -> context.getString(
                R.string.record_detail, record.sets, record.reps, formatDuration(record.exerciseMs), formatDuration(record.restMs),
            )
        }

        /** 날짜 + 시간: 12/01 19:30 (첫 세트를 시작한 시각) */
        fun formatWhen(epochMs: Long): String = SimpleDateFormat("MM/dd HH:mm", Locale.KOREA).format(Date(epochMs))

        /** 운동 · 휴식 시간: 06:00, 1시간 이상이면 1:05:00 */
        fun formatDuration(ms: Long): String {
            val totalSec = ms / 1000L
            val h = totalSec / 3600
            val m = (totalSec % 3600) / 60
            val s = totalSec % 60
            return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
            else String.format(Locale.US, "%02d:%02d", m, s)
        }
    }
}
