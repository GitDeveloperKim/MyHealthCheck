package com.example.myapplication01.ui.view

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 진행률만큼 시계를 칠하고 시간을 겹쳐 보여주는 시계 뷰 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ProgressClockViewTest {

    private lateinit var view: ProgressClockView

    @Before
    fun setUp() {
        view = ProgressClockView(ApplicationProvider.getApplicationContext())
        view.setImageResource(R.drawable.ic_alarm_clock_256)
    }

    @Test
    fun 기본값은_진행률0_시간표시없음() {
        assertEquals(0f, view.progress)
        assertNull(view.timeText)
    }

    @Test
    fun 진행률은_0과_1사이로_제한된다() {
        view.progress = 1.5f
        assertEquals(1f, view.progress)

        view.progress = -0.2f
        assertEquals(0f, view.progress)

        view.progress = 0.25f
        assertEquals(0.25f, view.progress)
    }

    @Test
    fun 채우는색과_시간글자를_바꿀수_있다() {
        view.fillColor = Color.GREEN
        view.timeText = "01:30"

        assertEquals(Color.GREEN, view.fillColor)
        assertEquals("01:30", view.timeText)

        view.timeText = null
        assertNull(view.timeText)
    }

    @Test
    fun 진행률과_시간을_설정한_상태로_그려도_오류가_나지_않는다() {
        view.measure(
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
        )
        view.layout(0, 0, 400, 400)
        view.fillColor = Color.RED
        view.progress = 0.6f
        view.timeText = "00:24"

        view.draw(Canvas(Bitmap.createBitmap(400, 400, Bitmap.Config.ARGB_8888)))
    }
}
