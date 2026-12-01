package com.example.myapplication01.data.photo

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import androidx.exifinterface.media.ExifInterface
import java.io.ByteArrayOutputStream
import kotlin.math.max

/**
 * 갤러리 사진을 저장용으로 손본다 (README 기획안 7장).
 * - 긴 변 [MAX_SIDE]px 이하로 줄임 (파노라마에서 많은 사진을 넘길 때 메모리 절약)
 * - 사진의 회전 정보(EXIF)대로 똑바로 세움 (휴대폰 카메라 사진은 대부분 회전 정보만 붙어 있다)
 * - JPEG 품질 [JPEG_QUALITY] 로 압축
 */
object PhotoImages {
    const val MAX_SIDE = 1080
    const val JPEG_QUALITY = 85

    /** 갤러리 사진을 읽어 줄이고 똑바로 세운다. 읽을 수 없는 파일이면 null */
    fun decodeForStorage(resolver: ContentResolver, uri: Uri, maxSide: Int = MAX_SIDE): Bitmap? {
        // 크기만 먼저 읽는다 (inJustDecodeBounds 일 때 decodeStream 은 항상 null 을 돌려주므로 결과는 bounds 로 확인)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        val stream = resolver.openInputStream(uri) ?: return null
        stream.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        // 큰 사진을 통째로 메모리에 올리지 않도록 2의 배수로 먼저 줄여서 읽는다
        val options = BitmapFactory.Options().apply { inSampleSize = sampleSize(bounds.outWidth, bounds.outHeight, maxSide) }
        val decoded = resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, options) } ?: return null

        val exif = resolver.openInputStream(uri)?.use { ExifInterface(it) }
        return orientAndFit(decoded, exif?.rotationDegrees ?: 0, exif?.isFlipped ?: false, maxSide)
    }

    /** 긴 변이 maxSide 의 2배 이상이면 절반씩 줄여 읽는다 (최종 크기는 [orientAndFit] 에서 맞춤) */
    fun sampleSize(width: Int, height: Int, maxSide: Int): Int {
        var sample = 1
        while (max(width, height) / (sample * 2) >= maxSide) sample *= 2
        return sample
    }

    /** 회전 · 좌우반전을 적용하고 긴 변을 maxSide 이하로 줄인다 (이미 작으면 키우지 않음) */
    fun orientAndFit(source: Bitmap, rotationDegrees: Int, flipped: Boolean, maxSide: Int = MAX_SIDE): Bitmap {
        val scale = minOf(1f, maxSide.toFloat() / max(source.width, source.height))
        if (rotationDegrees == 0 && !flipped && scale == 1f) return source
        val matrix = Matrix().apply {
            if (flipped) postScale(-1f, 1f)
            postRotate(rotationDegrees.toFloat())
            postScale(scale, scale)
        }
        val result = Bitmap.createBitmap(source, 0, 0, source.width, source.height, matrix, true)
        if (result !== source) source.recycle()
        return result
    }

    fun toJpeg(bitmap: Bitmap, quality: Int = JPEG_QUALITY): ByteArray =
        ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            out.toByteArray()
        }
}
