package com.example.myapplication01.ui.adapter

import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.R
import com.example.myapplication01.databinding.HealthItemBinding
import com.example.myapplication01.ui.activity.TimerActivity
import com.example.myapplication01.vo.HealthItem

/**
 * 운동 목록.
 * @param onDeleteRequest 사용자가 직접 추가한 운동의 휴지통 버튼을 누르거나 항목을 길게 눌렀을 때 (삭제 확인).
 *   기본 운동에는 휴지통이 없고 길게 눌러도 반응하지 않는다.
 */
class HealthAdapter(
    val healthItems: MutableList<HealthItem>,
    /** 항목을 눌렀을 때 (운동 설명 화면 열기) */
    private val onItemClick: ((HealthItem) -> Unit)? = null,
    private val onDeleteRequest: ((HealthItem) -> Unit)? = null,
) : RecyclerView.Adapter<HealthAdapter.ViewHolder>() {

    override fun getItemCount(): Int = healthItems.size

    /**
     * 목록을 새로 바꾼다 (DB 의 운동 목록이 바뀔 때).
     * 사용자가 입력해 둔 세트 · 횟수 · 무게 · 분은 같은 운동(exerciseId)이면 그대로 이어받는다.
     */
    fun submitItems(items: List<HealthItem>) {
        val previous = healthItems.filter { it.exerciseId != null }.associateBy { it.exerciseId }
        items.forEach { item ->
            previous[item.exerciseId]?.let {
                item.sets = it.sets
                item.reps = it.reps
                // 무게 · 분은 사용자가 고쳤을 때만 이어받고, 아니면 새 기본값(방금 끝낸 운동의 무게 등)을 쓴다
                if (it.weightText != it.defaultWeightText) item.weightText = it.weightText
                if (it.minutes != it.defaultMinutes) item.minutes = it.minutes
            }
        }
        healthItems.clear()
        healthItems.addAll(items)
        notifyDataSetChanged()
    }

    // 항목의 뷰를 가지는 뷰 홀더를 준비하려고 자동으로 호출
    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val binding = HealthItemBinding.inflate(
            LayoutInflater.from(parent.context), parent, false
        )
        return ViewHolder(binding, onItemClick, onDeleteRequest)
    }

    // 뷰 홀더의 뷰에 데이터를 출력하려고 자동으로 호출
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(healthItems[position])
    }

    class ViewHolder(
        private val binding: HealthItemBinding,
        private val onItemClick: ((HealthItem) -> Unit)? = null,
        private val onDeleteRequest: ((HealthItem) -> Unit)? = null,
    ) : RecyclerView.ViewHolder(binding.root) {
        /** 현재 이 뷰에 묶인 항목. 뷰가 재사용되므로 입력값은 항상 이 항목에 저장한다. */
        private var item: HealthItem? = null

        init {
            // 리스너는 뷰 홀더 생성 시 한 번만 등록 (bind 마다 등록하면 재사용 시 중복됨)
            binding.setsInput.doAfterTextChanged { text ->
                text?.toString()?.toIntOrNull()?.let { item?.sets = it }
            }
            binding.repsInput.doAfterTextChanged { text ->
                text?.toString()?.toIntOrNull()?.let { item?.reps = it }
            }
            binding.weightInput.doAfterTextChanged { text -> item?.weightText = text?.toString().orEmpty() }
            binding.minutesInput.doAfterTextChanged { text ->
                text?.toString()?.toIntOrNull()?.let { item?.minutes = it }
            }

            // 지우기: 휴지통 버튼 (직접 추가한 운동에만 보임) + 길게 누르기(지름길)
            binding.deleteButton.setOnClickListener {
                item?.takeIf { it.isCustom }?.let { onDeleteRequest?.invoke(it) }
            }
            binding.root.setOnLongClickListener {
                val current = item?.takeIf { it.isCustom } ?: return@setOnLongClickListener false
                onDeleteRequest?.invoke(current)
                onDeleteRequest != null
            }

            // 항목 누르기: 운동 설명 화면
            if (onItemClick != null) {
                binding.root.setOnClickListener { item?.let(onItemClick) }
            }

            // 시작 버튼: 근력은 세트 · 횟수 · 무게, 유산소는 분을 확인하고 타이머 화면으로 이동
            binding.startButton.setOnClickListener {
                val current = item ?: return@setOnClickListener
                val context = it.context
                if (current.isCardio) {
                    val minutes = readCount(binding.minutesInput, WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES)
                        ?: return@setOnClickListener
                    current.minutes = minutes
                    context.startActivity(
                        TimerActivity.cardioIntent(context, current.healthName, minutes, current.exerciseId, current.met)
                    )
                    return@setOnClickListener
                }
                val sets = readCount(binding.setsInput, 1, 99) ?: return@setOnClickListener
                val reps = readCount(binding.repsInput, 1, 999) ?: return@setOnClickListener
                val weight = when (val w = WorkoutInputs.readWeight(binding.weightInput.text.toString())) {
                    WorkoutInputs.Weight.Bodyweight -> null
                    is WorkoutInputs.Weight.Kg -> w.kg
                    WorkoutInputs.Weight.Invalid -> {
                        binding.weightInput.error = context.getString(R.string.exercise_weight_error)
                        binding.weightInput.requestFocus()
                        return@setOnClickListener
                    }
                }
                current.sets = sets
                current.reps = reps
                context.startActivity(
                    TimerActivity.newIntent(
                        context, current.healthName, sets, reps,
                        exerciseId = current.exerciseId,
                        category = current.category,
                        weightKg = weight,
                        met = current.met,
                    )
                )
            }
        }

        fun bind(item: HealthItem) {
            this.item = item
            binding.healthImage.setImageResource(item.healthImage)
            binding.healthName.text = item.healthName
            binding.healthDescription.text = item.healthDescription
            binding.customBadge.visibility = if (item.isCustom) View.VISIBLE else View.GONE
            binding.deleteButton.visibility = if (item.isCustom && onDeleteRequest != null) View.VISIBLE else View.GONE
            binding.deleteButton.contentDescription =
                binding.root.context.getString(R.string.exercise_delete_button, item.healthName)
            binding.strengthInputs.visibility = if (item.isCardio) View.GONE else View.VISIBLE
            binding.cardioInputs.visibility = if (item.isCardio) View.VISIBLE else View.GONE
            binding.setsInput.setText(item.sets.toString())
            binding.repsInput.setText(item.reps.toString())
            binding.weightInput.setText(item.weightText)
            binding.minutesInput.setText(item.minutes.toString())
            listOf(binding.setsInput, binding.repsInput, binding.weightInput, binding.minutesInput).forEach { it.error = null }
        }

        /** 입력칸의 숫자를 읽고 범위를 검사한다. 잘못되면 에러 표시 후 null. */
        private fun readCount(input: EditText, min: Int, max: Int): Int? {
            val value = input.text.toString().trim().toIntOrNull()
            if (value == null || value !in min..max) {
                input.error = input.context.getString(R.string.exercise_count_error, min, max)
                input.requestFocus()
                return null
            }
            return value
        }
    }
}
