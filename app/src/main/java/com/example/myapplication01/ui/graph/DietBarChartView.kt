package com.example.myapplication01.ui.graph

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import androidx.core.graphics.ColorUtils
import com.example.myapplication01.R
import kotlin.math.ceil

/**
 * 식단 그래프 (README 2차 기획 E-3): 날짜별 섭취 kcal 막대.
 * - 실제 기록: 진한 색 막대
 * - 입력 안 한 끼니(권장량으로 채움): 그 위에 **흐린 색 + 점선 테두리**로 쌓음
 * - 그날 권장 섭취량: 회색 점선 (날마다 활동 계수가 달라 막대마다 짧은 선)
 * - 운동 소모 kcal: 초록 선 + 점 ([showBurned] 일 때만)
 * 외부 차트 라이브러리 없이 Canvas 로 직접 그린다.
 */
class DietBarChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var data: DietChartData? = null
        set(value) {
            field = value
            invalidate()
        }

    var showBurned: Boolean = false
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val actualColor = ContextCompat.getColor(context, R.color.record_accent)
    private val burnedColor = ContextCompat.getColor(context, R.color.exercise_clock_fill)

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#757575")
        textSize = dp(11f)
    }
    private val actualPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = actualColor
    }
    /** 채운 값: 같은 색을 흐리게 */
    private val filledPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = ColorUtils.setAlphaComponent(actualColor, FILLED_ALPHA)
    }
    private val filledStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.2f)
        color = actualColor
        pathEffect = DashPathEffect(floatArrayOf(dp(3f), dp(2.5f)), 0f)
    }
    private val recommendedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(1.6f)
        color = Color.parseColor("#616161")
        pathEffect = DashPathEffect(floatArrayOf(dp(4f), dp(3f)), 0f)
    }
    private val burnedPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2f)
        color = burnedColor
        strokeJoin = Paint.Join.ROUND
    }
    private val burnedDotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        color = burnedColor
    }
    private val rect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val data = data ?: return
        val n = data.dates.size
        if (n == 0) return

        // 운동 그래프와 같은 여백 · 칸 (위아래로 같은 날짜가 맞도록, ChartAxis)
        val left = paddingLeft + dp(ChartAxis.LEFT_DP)
        val right = width - paddingRight - dp(ChartAxis.RIGHT_DP)
        val top = paddingTop + dp(ChartAxis.TOP_DP)
        val bottom = height - paddingBottom - dp(ChartAxis.BOTTOM_DP)
        if (right <= left || bottom <= top) return

        val maxY = DietChartData.niceMax(data.maxValue(showBurned))
        labelPaint.textAlign = Paint.Align.RIGHT
        for (i in 0..4) {
            val value = maxY / 4 * i
            val y = yOf(value, maxY, top, bottom)
            canvas.drawLine(left, y, right, y, gridPaint)
            canvas.drawText(shortKcal(value), left - dp(6f), y + dp(4f), labelPaint)
        }

        val slot = (right - left) / n
        val barWidth = minOf(slot * 0.6f, dp(28f))
        val labelEvery = if (n <= 7) 1 else ceil(n / 6.0).toInt()
        labelPaint.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            val cx = ChartAxis.x(i, n, left, right)
            val x0 = cx - barWidth / 2
            val x1 = cx + barWidth / 2
            val actualTop = yOf(data.actual[i], maxY, top, bottom)
            if (data.actual[i] > 0) {
                rect.set(x0, actualTop, x1, bottom)
                canvas.drawRect(rect, actualPaint)
            }
            if (data.filled[i] > 0) {
                val filledTop = yOf(data.actual[i] + data.filled[i], maxY, top, bottom)
                rect.set(x0, filledTop, x1, actualTop)
                canvas.drawRect(rect, filledPaint)
                val half = filledStrokePaint.strokeWidth / 2
                rect.set(x0 + half, filledTop + half, x1 - half, actualTop - half)
                canvas.drawRect(rect, filledStrokePaint)
            }
            data.recommended[i]?.let { r ->
                val y = yOf(r, maxY, top, bottom)
                canvas.drawLine(cx - slot * 0.45f, y, cx + slot * 0.45f, y, recommendedPaint)
            }
            if ((n - 1 - i) % labelEvery == 0) {
                canvas.drawText(data.label(i), cx, bottom + dp(16f), labelPaint)
            }
        }

        if (showBurned) {
            path.reset()
            for (i in 0 until n) {
                val x = ChartAxis.x(i, n, left, right)
                val y = yOf(data.burned[i], maxY, top, bottom)
                if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
            }
            canvas.drawPath(path, burnedPaint)
            for (i in 0 until n) {
                if (data.burned[i] > 0) canvas.drawCircle(ChartAxis.x(i, n, left, right), yOf(data.burned[i], maxY, top, bottom), dp(3f), burnedDotPaint)
            }
        }
    }

    private fun yOf(value: Int, maxY: Int, top: Float, bottom: Float): Float =
        bottom - (bottom - top) * value.coerceAtMost(maxY) / maxY

    companion object {
        /** 채운 값 막대의 투명도 (0~255) */
        const val FILLED_ALPHA = 70

        /** y축 글자: 1,500 → 1.5k, 800 → 800 */
        fun shortKcal(value: Int): String = when {
            value >= 1000 && value % 1000 == 0 -> "${value / 1000}k"
            value >= 1000 -> String.format(java.util.Locale.US, "%.1fk", value / 1000.0)
            else -> value.toString()
        }
    }
}
