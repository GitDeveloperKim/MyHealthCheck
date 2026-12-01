package com.example.myapplication01.ui.adapter

import android.content.Intent
import android.view.LayoutInflater
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.widget.doAfterTextChanged
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication01.R
import com.example.myapplication01.databinding.HealthItemBinding
import com.example.myapplication01.ui.activity.HealthActivity
import com.example.myapplication01.ui.activity.TimerActivity
import com.example.myapplication01.vo.HealthItem

class HealthAdapter(val healthItems: MutableList<HealthItem>) :
    RecyclerView.Adapter<HealthAdapter.ViewHolder>() {

    override fun getItemCount(): Int = healthItems.size

    /**
     * 목록을 새로 바꾼다 (DB 의 운동 목록이 바뀔 때).
     * 사용자가 입력해 둔 세트/횟수는 같은 운동(exerciseId)이면 그대로 이어받는다.
     */
    fun submitItems(items: List<HealthItem>) {
        val previous = healthItems.filter { it.exerciseId != null }.associateBy { it.exerciseId }
        items.forEach { item ->
            previous[item.exerciseId]?.let {
                item.sets = it.sets
                item.reps = it.reps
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
        return ViewHolder(binding)
    }

    // 뷰 홀더의 뷰에 데이터를 출력하려고 자동으로 호출
    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        holder.bind(healthItems[position])
    }

    class ViewHolder(private val binding: HealthItemBinding) : RecyclerView.ViewHolder(binding.root) {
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

            // 항목 클릭: 기존처럼 운동 상세(HealthActivity)로 이동
            binding.root.setOnClickListener {
                val current = item ?: return@setOnClickListener
                val intent = Intent(it.context, HealthActivity::class.java)
                intent.putExtra("name", current.healthName)
                it.context.startActivity(intent)
            }

            // 시작 버튼: 세트/횟수를 확인하고 타이머 화면으로 이동
            binding.startButton.setOnClickListener {
                val current = item ?: return@setOnClickListener
                val sets = readCount(binding.setsInput, 1, 99) ?: return@setOnClickListener
                val reps = readCount(binding.repsInput, 1, 999) ?: return@setOnClickListener
                current.sets = sets
                current.reps = reps
                it.context.startActivity(
                    TimerActivity.newIntent(
                        it.context, current.healthName, sets, reps,
                        exerciseId = current.exerciseId,
                        category = current.category,
                    )
                )
            }
        }

        fun bind(item: HealthItem) {
            this.item = item
            binding.healthImage.setImageResource(item.healthImage)
            binding.healthName.text = item.healthName
            binding.healthDescription.text = item.healthDescription
            binding.setsInput.setText(item.sets.toString())
            binding.repsInput.setText(item.reps.toString())
            binding.setsInput.error = null
            binding.repsInput.error = null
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
