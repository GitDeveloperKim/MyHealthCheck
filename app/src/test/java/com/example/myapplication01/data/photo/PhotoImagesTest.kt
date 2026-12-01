package com.example.myapplication01.data.photo

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 저장용 사진 손보기: 크기 줄이기, 회전, JPEG 압축 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PhotoImagesTest {

    private fun bitmap(w: Int, h: Int) = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.RED) }

    @Test
    fun 큰_사진은_2의_배수로_먼저_줄여서_읽는다() {
        assertEquals(1, PhotoImages.sampleSize(1080, 720, 1080))
        assertEquals(1, PhotoImages.sampleSize(2000, 1500, 1080))
        assertEquals(2, PhotoImages.sampleSize(4000, 3000, 1080))
        assertEquals(4, PhotoImages.sampleSize(8000, 6000, 1080))
    }

    @Test
    fun 긴변을_1080px로_줄인다() {
        val result = PhotoImages.orientAndFit(bitmap(2000, 1000), rotationDegrees = 0, flipped = false)

        assertEquals(1080, result.width)
        assertEquals(540, result.height)
    }

    @Test
    fun 이미_작은_사진은_키우지_않는다() {
        val source = bitmap(800, 600)

        val result = PhotoImages.orientAndFit(source, rotationDegrees = 0, flipped = false)

        assertSame(source, result)
    }

    @Test
    fun 회전정보대로_똑바로_세운다() {
        // 세로로 찍었지만 가로로 저장되고 "90도 돌려라" 정보만 붙은 카메라 사진
        val result = PhotoImages.orientAndFit(bitmap(1600, 1200), rotationDegrees = 90, flipped = false)

        assertEquals(810, result.width)
        assertEquals(1080, result.height)
    }

    @Test
    fun JPEG으로_압축한다() {
        val jpeg = PhotoImages.toJpeg(bitmap(100, 50))

        assertEquals(0xFF.toByte(), jpeg[0])
        assertEquals(0xD8.toByte(), jpeg[1])
        val decoded = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        assertEquals(100, decoded.width)
        assertTrue(jpeg.size < 100 * 50 * 4)
    }
}
