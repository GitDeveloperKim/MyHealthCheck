package com.example.myapplication01.ui.graph

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.max
import kotlin.math.min

class SmoothCurveTest {

    private fun xs(n: Int) = FloatArray(n) { it * 100f }

    /** 베지어 곡선 위의 점 (t = 0..1) */
    private fun pointY(y0: Float, s: SmoothCurve.Segment, t: Float): Float {
        val u = 1 - t
        return u * u * u * y0 + 3 * u * u * t * s.c1y + 3 * u * t * t * s.c2y + t * t * t * s.endY
    }

    /** 모든 구간에서 곡선이 양 끝 값 사이에 머무는지 (조금씩 샘플링) */
    private fun assertStaysBetweenPoints(ys: FloatArray) {
        val segments = SmoothCurve.segments(xs(ys.size), ys)
        segments.forEachIndexed { k, s ->
            val lo = min(ys[k], ys[k + 1]) - 1e-3f
            val hi = max(ys[k], ys[k + 1]) + 1e-3f
            for (i in 0..20) {
                val y = pointY(ys[k], s, i / 20f)
                assertTrue("구간 $k 에서 $y 가 [$lo, $hi] 를 벗어남", y in lo..hi)
            }
        }
    }

    @Test
    fun 점이_2개_미만이면_곡선이_없다() {
        assertTrue(SmoothCurve.segments(floatArrayOf(), floatArrayOf()).isEmpty())
        assertTrue(SmoothCurve.segments(floatArrayOf(0f), floatArrayOf(5f)).isEmpty())
    }

    @Test
    fun 구간마다_다음_점에서_끝난다() {
        val ys = floatArrayOf(0f, 3f, 1f, 4f)

        val segments = SmoothCurve.segments(xs(4), ys)

        assertEquals(3, segments.size)
        segments.forEachIndexed { k, s ->
            assertEquals(xs(4)[k + 1], s.endX)
            assertEquals(ys[k + 1], s.endY)
        }
    }

    @Test
    fun 운동_안한날_0_사이에서_0_아래로_내려가지_않는다() {
        // 그래프에서 흔한 모양: 0, 0, 5, 0, 0 (가운데 하루만 운동)
        assertStaysBetweenPoints(floatArrayOf(0f, 0f, 5f, 0f, 0f))
    }

    @Test
    fun 값이_급하게_바뀌어도_튀어나가지_않는다() {
        assertStaysBetweenPoints(floatArrayOf(0f, 12f, 1f, 1f, 20f, 0f, 3f))
        assertStaysBetweenPoints(floatArrayOf(1f, 2f, 3f, 30f, 31f, 32f))
    }

    @Test
    fun 같은_값이_이어지면_평평하다() {
        val segments = SmoothCurve.segments(xs(3), floatArrayOf(2f, 2f, 2f))

        segments.forEach {
            assertEquals(2f, it.c1y)
            assertEquals(2f, it.c2y)
        }
    }

    @Test
    fun 직선이_아니라_곡선이다() {
        // 0 → 4 → 8 처럼 고르게 오르는 구간이 아니라, 꺾이는 곳에서는 제어점이 직선 위에 있지 않다
        val ys = floatArrayOf(0f, 1f, 6f, 6.5f)
        val s = SmoothCurve.segments(xs(4), ys)[1]
        // 직선이라면 c1y = 1 + (6-1)/3 ≈ 2.67
        assertTrue(kotlin.math.abs(s.c1y - (1f + 5f / 3f)) > 0.1f)
    }
}
