package com.example.myapplication01.ui.graph

import kotlin.math.sqrt

/**
 * 점들을 부드러운 곡선으로 잇기 위한 베지어 제어점 계산 — 단조 3차 보간 (Fritsch–Carlson).
 *
 * 일반 곡선(Catmull-Rom 등)은 값이 급하게 바뀌는 곳에서 곡선이 튀어나가
 * 0 아래(음수 세트)나 실제보다 큰 값처럼 보일 수 있다. 이 방식은 두 점 사이 구간에서
 * 곡선이 항상 두 점의 값 사이에 머물러서, 부드러우면서도 값을 왜곡하지 않는다.
 */
object SmoothCurve {

    /** 구간 하나 (점 i → i+1) 의 3차 베지어: 시작점은 앞 구간의 끝점 */
    data class Segment(
        val c1x: Float, val c1y: Float,
        val c2x: Float, val c2y: Float,
        val endX: Float, val endY: Float,
    )

    /** xs 는 증가하는 순서. 점이 2개 미만이면 빈 목록 */
    fun segments(xs: FloatArray, ys: FloatArray): List<Segment> {
        require(xs.size == ys.size)
        val n = xs.size
        if (n < 2) return emptyList()

        // 각 구간의 기울기
        val h = FloatArray(n - 1) { xs[it + 1] - xs[it] }
        val d = FloatArray(n - 1) { (ys[it + 1] - ys[it]) / h[it] }

        // 각 점의 접선 기울기: 양옆 기울기의 부호가 다르면(꼭짓점) 0 → 그 점에서 평평하게 꺾임
        val m = FloatArray(n)
        m[0] = d[0]
        m[n - 1] = d[n - 2]
        for (k in 1 until n - 1) {
            m[k] = if (d[k - 1] * d[k] <= 0f) 0f else (d[k - 1] + d[k]) / 2f
        }

        // 튀어나감 방지: 평평한 구간은 양 끝 접선 0, 접선이 너무 가파르면 줄인다
        for (k in 0 until n - 1) {
            if (d[k] == 0f) {
                m[k] = 0f
                m[k + 1] = 0f
                continue
            }
            val a = m[k] / d[k]
            val b = m[k + 1] / d[k]
            val s = a * a + b * b
            if (s > 9f) {
                val t = 3f / sqrt(s)
                m[k] = t * a * d[k]
                m[k + 1] = t * b * d[k]
            }
        }

        return List(n - 1) { k ->
            val third = h[k] / 3f
            Segment(
                c1x = xs[k] + third, c1y = ys[k] + m[k] * third,
                c2x = xs[k + 1] - third, c2y = ys[k + 1] - m[k + 1] * third,
                endX = xs[k + 1], endY = ys[k + 1],
            )
        }
    }
}
