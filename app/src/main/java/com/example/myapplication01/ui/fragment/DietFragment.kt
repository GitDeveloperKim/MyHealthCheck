package com.example.myapplication01.ui.fragment

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import com.example.myapplication01.databinding.FragmentDietBinding

/**
 * 입력하기 > Diet 탭: 식단 기록 (README 2차 기획 D).
 * 2단계에서는 자리만 만들어 두고 "준비 중" 안내. 식사 4종류 · 사진 · 음식 · kcal 기록은 4단계에서.
 */
class DietFragment : Fragment() {

    private var _binding: FragmentDietBinding? = null

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDietBinding.inflate(inflater, container, false)
        return _binding!!.root
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }
}
