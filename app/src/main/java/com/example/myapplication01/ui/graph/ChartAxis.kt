package com.example.myapplication01.ui.graph

/**
 * Graph 탭의 운동 그래프와 식단 그래프가 함께 쓰는 x축 배치.
 * 두 그래프를 위아래로 놓았을 때 같은 날짜가 같은 세로줄에 오도록 여백과 칸을 똑같이 맞춘다.
 * x축은 날짜마다 같은 너비의 칸으로 나누고, 점 · 막대는 칸 가운데에 둔다.
 */
internal object ChartAxis {
    /** 왼쪽 여백 (y축 글자 자리) */
    const val LEFT_DP = 36f
    const val RIGHT_DP = 4f
    const val TOP_DP = 8f
    /** 아래 여백 (날짜 글자 자리) */
    const val BOTTOM_DP = 22f

    /** i 번째 칸의 가운데 x */
    fun x(i: Int, n: Int, left: Float, right: Float): Float = left + (right - left) / n * (i + 0.5f)
}
