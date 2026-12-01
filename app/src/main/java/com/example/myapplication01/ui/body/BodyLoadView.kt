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
 * 프로필 body 그림 + 부위별 부하 표시 (README 기획안 5장).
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
            setImageResource(BodyRegions.forSex(value).imageRes)
            invalidate()
        }

    /** 부위별 부하 단계. 그림에 영역이 없는 부위(다리 · 등)는 칠하지 않는다 */
    var loads: Map<ExerciseCategory, LoadLevel> = emptyMap()
        set(value) {
            field = value
            invalidate()
        }

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        // 레이어에 먼저 그린 그림 위에, 그림이 있는 픽셀에만 덧칠
        xfermode = PorterDuffXfermode(PorterDuff.Mode.SRC_ATOP)
    }
    private val drawnRect = RectF()
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        val painted = loads.filterValues { it != LoadLevel.NONE }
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

        val regions = BodyRegions.forSex(sex).regions
        painted.forEach { (category, level) ->
            fillPaint.color = ContextCompat.getColor(context, colorOf(level))
            fillPaint.alpha = FILL_ALPHA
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

        @ColorRes
        fun colorOf(level: LoadLevel): Int = when (level) {
            LoadLevel.YELLOW -> R.color.load_yellow
            LoadLevel.ORANGE -> R.color.load_orange
            LoadLevel.RED -> R.color.load_red
            LoadLevel.NONE -> android.R.color.transparent
        }
    }
}
