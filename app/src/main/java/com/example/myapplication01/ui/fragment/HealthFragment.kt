package com.example.myapplication01.ui.fragment

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import androidx.appcompat.app.AlertDialog
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.ui.activity.ExerciseDetailActivity
import com.example.myapplication01.ui.activity.ExerciseEditActivity
import kotlinx.coroutines.withContext
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.databinding.FragmentHealthBinding
import com.example.myapplication01.ui.ExerciseImages
import com.example.myapplication01.ui.adapter.HealthAdapter
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.vo.HealthItem
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOf
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.LastSessionRow
import com.example.myapplication01.ui.exercise.WorkoutInputs
import kotlin.math.roundToInt

/**
 * 운동 목록 화면. DB(exercise 테이블)의 기본 운동 + 이 사용자가 추가한 운동을 보여준다.
 * - 운동을 누르면 운동 설명 화면(ExerciseDetailActivity).
 * - 오른쪽 아래 떠 있는 [+] 버튼으로 운동을 직접 추가할 수 있다 (ExerciseEditActivity).
 * - 직접 추가한 운동은 "내 운동" 표시와 휴지통 버튼이 붙고, 휴지통(또는 길게 누르기)으로 목록에서 지울 수 있다 (지난 기록은 유지).
 * DB 가 바뀌면 목록도 자동으로 갱신된다.
 */
class HealthFragment : Fragment() {
    private val healthAdapter = HealthAdapter(
        mutableListOf(),
        onItemClick = { item -> item.exerciseId?.let { startActivity(ExerciseDetailActivity.newIntent(requireContext(), it)) } },
        onDeleteRequest = { item -> confirmDelete(item) },
    )
    private var binding: FragmentHealthBinding? = null

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?,
        savedInstanceState: Bundle?
    ): View? {
        binding = FragmentHealthBinding.inflate(inflater, container, false)
        return binding?.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        binding?.recyclerView?.adapter = healthAdapter
        binding?.addExerciseButton?.setOnClickListener {
            startActivity(ExerciseEditActivity.newIntent(requireContext()))
        }

        val db = AppDatabase.getInstance(requireContext())
        val ownerId = OwnerId.current(requireContext())
        // 유산소는 지난번 기록의 분으로 입력칸을 채운다 (사용자가 이미 고친 값은 submitItems 가 이어받음)
        val lastSessions = ownerId?.let { db.workoutRecordDao().observeLastSessions(it) } ?: flowOf(emptyList())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(db.exerciseDao().observeVisible(ownerId), lastSessions) { exercises, last ->
                    val byExercise = last.associateBy { it.exerciseId }
                    exercises.map { it.toHealthItem(byExercise[it.id]) }
                }.collect { healthAdapter.submitItems(it) }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding?.recyclerView?.adapter = null
        binding = null
    }

    /**
     * 직접 추가한 운동 삭제 확인.
     * 행은 남기고 숨긴다(is_deleted) → 그 운동으로 남긴 지난 운동 기록 · 그래프 · 달력은 그대로.
     */
    private fun confirmDelete(item: HealthItem) {
        val id = item.exerciseId ?: return
        val context = requireContext()
        AlertDialog.Builder(context)
            .setTitle(getString(R.string.exercise_delete_title, DefaultExerciseGuides.displayName(context, item.healthName)))
            .setMessage(R.string.exercise_delete_message)
            .setPositiveButton(R.string.exercise_delete_confirm) { _, _ ->
                viewLifecycleOwner.lifecycleScope.launch {
                    withContext(AppDispatchers.io) { AppDatabase.getInstance(context).exerciseDao().markDeleted(id) }
                }
            }
            .setNegativeButton(R.string.exercise_delete_cancel, null)
            .show()
    }

    private fun ExerciseEntity.toHealthItem(last: LastSessionRow?) = HealthItem(
        healthImage = ExerciseImages.resolve(imageResName),
        healthName = name,
        healthDescription = DefaultExerciseGuides.displayDescription(requireContext(), this),
        minutes = last?.takeIf { category == ExerciseCategory.CARDIO }
            ?.let { (it.exerciseMs / 60_000.0).roundToInt().coerceIn(WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES) }
            ?: WorkoutInputs.DEFAULT_CARDIO_MINUTES,
        met = met,
        exerciseId = id,
        category = category,
        isCustom = ownerId != null,
    )
}
