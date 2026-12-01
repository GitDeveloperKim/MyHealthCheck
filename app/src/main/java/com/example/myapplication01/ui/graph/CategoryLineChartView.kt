package com.example.myapplication01.ui.graph

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.util.AttributeSet
import android.view.View
import androidx.core.content.ContextCompat
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.ui.CategoryStyle
import kotlin.math.ceil

/**
 * 부위별 세트 수 곡선 그래프 (README 기획안 3장). 점들을 부드러운 곡선으로 잇는다([SmoothCurve]).
 * x축: 날짜(30일 보기는 주), y축: 완료 세트 수, 선 색: 부위 (가슴 파랑 · 등 초록 · 다리 보라 · 팔 청록 · 배 분홍).
 * 외부 차트 라이브러리 없이 Canvas 로 직접 그린다.
 */
class CategoryLineChartView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : View(context, attrs) {

    var data: CategoryChartData? = null
        set(value) {
            field = value
            invalidate()
        }

    /** 범례에서 눌러 숨긴 부위 */
    var hiddenCategories: Set<ExerciseCategory> = emptySet()
        set(value) {
            field = value
            invalidate()
        }

    private val density = resources.displayMetrics.density
    private fun dp(v: Float) = v * density

    private val gridPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#E0E0E0")
        strokeWidth = dp(1f)
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#757575")
        textSize = dp(11f)
    }
    private val linePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(2.5f)
        strokeJoin = Paint.Join.ROUND
        strokeCap = Paint.Cap.ROUND
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.FILL }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val data = data ?: return
        val n = data.dates.size
        if (n == 0) return

        val left = paddingLeft + dp(28f)
        // 마지막 날짜 글자(가운데 정렬)가 오른쪽 끝에서 잘리지 않을 만큼 띄운다
        val right = width - paddingRight - maxOf(dp(8f), labelPaint.measureText(if (data.weekly) "00/00~" else "00/00") / 2 + dp(2f))
        val top = paddingTop + dp(8f)
        val bottom = height - paddingBottom - dp(22f)
        if (right <= left || bottom <= top) return

        // y축: 0 ~ niceMax, 4칸
        val maxY = CategoryChartData.niceMax(data.maxValue)
        val step = maxY / 4
        labelPaint.textAlign = Paint.Align.RIGHT
        for (i in 0..4) {
            val value = step * i
            val y = yOf(value, maxY, top, bottom)
            canvas.drawLine(left, y, right, y, gridPaint)
            canvas.drawText(value.toString(), left - dp(6f), y + dp(4f), labelPaint)
        }

        // x축 날짜: 7일이면 매일, 30일이면 약 6개만
        val labelEvery = if (n <= 7) 1 else ceil(n / 6.0).toInt()
        labelPaint.textAlign = Paint.Align.CENTER
        for (i in 0 until n) {
            // 오늘(마지막)부터 거꾸로 일정한 간격 → 날짜 글자 사이가 고르고 오늘은 항상 표시
            if ((n - 1 - i) % labelEvery == 0) {
                canvas.drawText(data.label(i), xOf(i, n, left, right), bottom + dp(16f), labelPaint)
            }
        }

        // 부위별 선 (+ 기간이 짧으면 점)
        val drawDots = n <= 14
        ExerciseCategory.values().forEach { category ->
            if (category in hiddenCategories) return@forEach
            val values = data.series[category] ?: return@forEach
            val color = ContextCompat.getColor(context, CategoryStyle.color(category))
            linePaint.color = color
            dotPaint.color = color
            // 점들을 부드러운 곡선으로 잇는다 (값 사이를 벗어나지 않는 단조 3차 보간)
            val xs = FloatArray(values.size) { xOf(it, n, left, right) }
            val ys = FloatArray(values.size) { yOf(values[it], maxY, top, bottom) }
            path.reset()
            path.moveTo(xs[0], ys[0])
            SmoothCurve.segments(xs, ys).forEach { s ->
                path.cubicTo(s.c1x, s.c1y, s.c2x, s.c2y, s.endX, s.endY)
            }
            canvas.drawPath(path, linePaint)
            if (drawDots) {
                values.forEachIndexed { i, v ->
                    if (v > 0) canvas.drawCircle(xOf(i, n, left, right), yOf(v, maxY, top, bottom), dp(3.5f), dotPaint)
                }
            }
        }
    }

    private fun xOf(i: Int, n: Int, left: Float, right: Float): Float =
        if (n == 1) (left + right) / 2 else left + (right - left) * i / (n - 1)

    private fun yOf(value: Int, maxY: Int, top: Float, bottom: Float): Float =
        bottom - (bottom - top) * value / maxY
}
