package com.example.myapplication01.ui.body

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.util.AttributeSet
import androidx.annotation.ColorRes
import androidx.appcompat.widget.AppCompatImageView
import androidx.core.content.ContextCompat
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.vo.Sex

/**
 * 프로필 전신 그림(앞모습 또는 뒷모습) + 부위별 부하 표시 (README 기획안 5장 · 7단계).
 * 앞모습 · 뒷모습은 이 뷰를 두 개 두고 [side] 만 다르게 쓴다.
 * 어제까지 연속으로 운동한 부위를 🟡(1일) 🟠(2일) 🔴(3일 이상) 반투명 색으로 칠한다.
 * 색은 그림이 있는 픽셀에만 들어간다(투명한 배경에는 칠하지 않음).
 */
class BodyLoadView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
) : AppCompatImageView(context, attrs) {

    var sex: Sex? = null
        set(value) {
            field = value
            updateImage()
        }

    /** 앞모습(가슴 · 배 · 팔 · 다리) / 뒷모습(등 · 팔 · 다리) */
    var side: BodyRegions.Side = BodyRegions.Side.FRONT
        set(value) {
            field = value
            updateImage()
        }

    private fun updateImage() {
        setImageResource(BodyRegions.forSex(sex, side).imageRes)
        invalidate()
    }

    /** 부위별 부하 단계. 이 면(앞/뒤) 그림에 영역이 없는 부위는 칠하지 않는다 */
    var loads: Map<ExerciseCategory, LoadLevel> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    /**
     * 오늘 운동한 부위 — 어제까지의 부하 색(🟡🟠🔴)이 없는 부위만 노랑보다 연한 베이지로 칠한다.
     * 부하 계산 · 추천에는 들어가지 않는 "오늘 했어요" 표시 (부하 색이 있으면 부하 색이 우선).
     */
    var trainedToday: Set<ExerciseCategory> = emptySet()
        set(value) {
            field = value
            invalidate()
        }

    /** 운동 설명 화면: 이 운동의 주요 부위를 강조색으로 칠한다 (부하 표시와 따로 씀) */
    var highlight: Set<ExerciseCategory> = emptySet()
        set(value) {
            field = value
            invalidate()
        }

    /** 덧칠 켜기 / 끄기. 끄면 그림만 보인다 (부하 · 오늘 표시 모두) */
    var colorsEnabled: Boolean = true
        set(value) {
            field = value
            invalidate()
        }

    /** 실제로 칠할 부위 → (색, 투명도). 덧칠을 껐으면 비어 있다 */
    fun paints(): Map<ExerciseCategory, Pair<Int, Int>> {
        if (!colorsEnabled) return emptyMap()
        val result = LinkedHashMap<ExerciseCategory, Pair<Int, Int>>()
        highlight.forEach { result[it] = R.color.exercise_highlight to FILL_ALPHA }
        trainedToday.forEach { result[it] = R.color.load_today to TODAY_ALPHA }
        loads.filterValues { it != LoadLevel.NONE }.forEach { (category, level) -> result[category] = colorOf(level) to FILL_ALPHA }
        return result
    }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        // 레이어에 먼저 그린 그림 위에, 그림이 있는 픽셀에만 덧칠
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val drawnRect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val painted = paints()
        val d = drawable
        if (painted.isEmpty() || d == null) {
            super.onDraw(canvas)
            return
        }
        val layer = canvas.saveLayer(0f, 0f, width.toFloat(), height.toFloat(), null)
        super.onDraw(canvas)

        // 그림이 실제로 그려진 영역 (scaleType / padding 반영)
        drawnRect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        imageMatrix.mapRect(drawnRect)
        drawnRect.offset(paddingLeft.toFloat(), paddingTop.toFloat())

        val regions = BodyRegions.forSex(sex, side).regions
        painted.forEach { (category, paint) ->
            val (colorRes, alpha) = paint
            fillPaint.color = ContextCompat.getColor(context, colorRes)
            fillPaint.alpha = alpha
            regions[category].orEmpty().forEach { polygon ->
                path.reset()
                val p = polygon.points
                for (i in p.indices step 2) {
                    val x = drawnRect.left + p[i] * drawnRect.width()
                    val y = drawnRect.top + p[i + 1] * drawnRect.height()
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                path.close()
                canvas.drawPath(path, fillPaint)
            }
        }
        canvas.restoreToCount(layer)
    }

    companion object {
        /** 반투명 (0~255) — 근육 선이 비쳐 보이게 */
        const val FILL_ALPHA = 150
        /** 오늘 운동한 부위 (색 자체가 연한 베이지) */
        const val TODAY_ALPHA = 150

        @ColorRes
        fun colorOf(level: LoadLevel): Int = when (level) {
            LoadLevel.YELLOW -> R.color.load_yellow
            LoadLevel.ORANGE -> R.color.load_orange
            LoadLevel.RED -> R.color.load_red
            LoadLevel.NONE -> android.R.color.transparent
        }
    }
}
