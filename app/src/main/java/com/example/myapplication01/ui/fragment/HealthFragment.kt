package com.example.myapplication01.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.databinding.FragmentHealthBinding
import com.example.myapplication01.ui.ExerciseImages
import com.example.myapplication01.ui.adapter.HealthAdapter
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.vo.HealthItem
import kotlinx.coroutines.launch

/**
 * 운동 목록 화면. DB(exercise 테이블)의 기본 운동 + 이 사용자가 추가한 운동을 보여준다.
 * DB 가 바뀌면(운동 추가 화면 구현 예정) 목록도 자동으로 갱신된다.
 */
class HealthFragment : Fragment() {
    private val healthAdapter = HealthAdapter(mutableListOf())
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

        val dao = AppDatabase.getInstance(requireContext()).exerciseDao()
        val ownerId = OwnerId.current(requireContext())
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                dao.observeVisible(ownerId).collect { exercises ->
                    healthAdapter.submitItems(exercises.map { it.toHealthItem() })
                }
            }
        }
    }

    override fun onDestroyView() {
        super.onDestroyView()
        binding?.recyclerView?.adapter = null
        binding = null
    }

    private fun ExerciseEntity.toHealthItem() = HealthItem(
        healthImage = ExerciseImages.resolve(imageResName),
        healthName = name,
        healthDescription = description,
        exerciseId = id,
        category = category,
    )
}
