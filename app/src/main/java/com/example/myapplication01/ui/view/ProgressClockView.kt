package com.example.myapplication01.ui.view

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.PorterDuff
import android.graphics.PorterDuffXfermode
import android.graphics.RectF
import android.graphics.Typeface
import android.util.AttributeSet
import androidx.annotation.ColorInt
import androidx.appcompat.widget.AppCompatImageView

/**
 * 타이머 진행 상황을 보여주는 시계 이미지.
 * [progress] (0~1) 만큼 시계 문자판이 12시 방향부터 시계방향으로 [fillColor] 로 물든다.
 * (운동 중에는 녹색, 휴식 중에는 빨강)
 * 색은 MULTIPLY 로 겹쳐 그려서 시곗바늘과 눈금은 그대로 보인다.
 * [timeText] 가 있으면 문자판 가운데에 반투명 흰 바탕과 함께 겹쳐 표시한다.
 */
class ProgressClockView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = 0,
) : AppCompatImageView(context, attrs, defStyleAttr) {

    /** 0 = 시작(원래 시계), 1 = 끝(문자판 전체가 물듦) */
    var progress: Float = 0f
        set(value) {
            val v = value.coerceIn(0f, 1f)
            if (field == v) return
            field = v
            invalidate()
        }

    @ColorInt
    var fillColor: Int = Color.RED
        set(value) {
            if (field == value) return
            field = value
            fillPaint.color = value
            invalidate()
        }

    /** 문자판 가운데에 겹쳐 보여줄 시간 (예: "01:30"). null 이면 표시 안 함 */
    var timeText: String? = null
        set(value) {
            if (field == value) return
            field = value
            invalidate()
        }

    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.parseColor("#37474F")
        textAlign = Paint.Align.CENTER
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val textBgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.argb(215, 255, 255, 255)
    }
    private val textBgRect = RectF()

    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = fillColor
        xfermode = PorterDuffXfermode(PorterDuff.Mode.MULTIPLY)
    }
    private val drawnRect = RectF()
    private val faceRect = RectF()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val d = drawable ?: return
        if (progress <= 0f && timeText == null) return

        // 이미지가 실제로 그려진 영역 (scaleType / padding 반영)
        drawnRect.set(0f, 0f, d.intrinsicWidth.toFloat(), d.intrinsicHeight.toFloat())
        imageMatrix.mapRect(drawnRect)
        drawnRect.offset(paddingLeft.toFloat(), paddingTop.toFloat())

        // ic_alarm_clock_256 의 노란 문자판: 중심 정가운데, 반지름 = 이미지 크기의 약 37.5%
        val cx = drawnRect.centerX()
        val cy = drawnRect.centerY()
        val r = drawnRect.width() * FACE_RADIUS_RATIO
        faceRect.set(cx - r, cy - r, cx + r, cy + r)

        // 12시(-90°) 부터 시계방향으로 진행률만큼
        if (progress > 0f) canvas.drawArc(faceRect, -90f, 360f * progress, true, fillPaint)

        timeText?.let { drawTime(canvas, it, cx, cy, r) }
    }

    /** 문자판 가운데에 시간 숫자를 그린다. 바늘 위에서도 읽히도록 둥근 흰 바탕을 깐다 */
    private fun drawTime(canvas: Canvas, text: String, cx: Float, cy: Float, faceRadius: Float) {
        textPaint.textSize = faceRadius * TEXT_SIZE_RATIO
        val fm = textPaint.fontMetrics
        val halfW = textPaint.measureText(text) / 2f + textPaint.textSize * 0.3f
        val halfH = (fm.descent - fm.ascent) / 2f + textPaint.textSize * 0.05f
        textBgRect.set(cx - halfW, cy - halfH, cx + halfW, cy + halfH)
        canvas.drawRoundRect(textBgRect, halfH, halfH, textBgPaint)
        // 글자의 세로 중앙을 cy 에 맞춘다
        canvas.drawText(text, cx, cy - (fm.ascent + fm.descent) / 2f, textPaint)
    }

    private companion object {
        const val FACE_RADIUS_RATIO = 0.375f
        /** 시간 글자 크기 = 문자판 반지름 × 이 값 */
        const val TEXT_SIZE_RATIO = 0.42f
    }
}
