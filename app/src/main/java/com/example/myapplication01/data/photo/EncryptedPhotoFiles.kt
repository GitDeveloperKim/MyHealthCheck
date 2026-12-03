package com.example.myapplication01.data.photo

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.myapplication01.data.security.ByteCipher
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * 앱 내부 저장소의 한 폴더([dirName])에 사진을 암호화해서 저장한다 — 운동 방법 사진 · 식사 사진이 함께 쓴다.
 * - 갤러리 원본을 줄이고 똑바로 세운 뒤([PhotoImages]) JPEG → AES-256-GCM 암호화 → 임시 파일에 쓰고 바꿔치기.
 * - DB 에는 filesDir 기준 상대 경로만 저장한다. 이 폴더 밖 경로는 읽지도 지우지도 않는다.
 *
 * 모든 함수는 파일을 다루므로 메인 스레드가 아닌 곳에서 부른다.
 */
abstract class EncryptedPhotoFiles(
    private val filesDir: File,
    private val cipher: ByteCipher,
    private val dirName: String,
) {

    /** 갤러리에서 고른 사진을 relativePath 에 저장(있으면 교체). 저장한 상대 경로, 읽을 수 없으면 null */
    protected fun saveUriAt(resolver: ContentResolver, uri: Uri, relativePath: String): String? {
        val bitmap = try {
            PhotoImages.decodeForStorage(resolver, uri)
        } catch (e: IOException) {
            Log.w(TAG, "사진을 읽을 수 없습니다", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "사진 접근 권한이 없습니다", e)
            null
        } ?: return null
        return try {
            saveAt(bitmap, relativePath)
        } finally {
            bitmap.recycle()
        }
    }

    protected fun saveAt(bitmap: Bitmap, relativePath: String): String {
        val file = requireNotNull(fileOf(relativePath)) { "저장 폴더 밖 경로: $relativePath" }
        file.parentFile?.mkdirs()
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(cipher.encrypt(PhotoImages.toJpeg(bitmap)))
        if (!temp.renameTo(file)) {
            file.delete()
            check(temp.renameTo(file)) { "사진 파일을 저장할 수 없습니다: $relativePath" }
        }
        return relativePath
    }

    /** 복호화해서 읽는다. 없거나 열 수 없으면 null */
    fun load(relativePath: String): Bitmap? {
        val file = fileOf(relativePath) ?: return null
        if (!file.exists()) return null
        return try {
            val jpeg = cipher.decrypt(file.readBytes())
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "사진을 복호화할 수 없습니다: $relativePath", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "사진 파일을 읽을 수 없습니다: $relativePath", e)
            null
        }
    }

    fun delete(relativePath: String) {
        fileOf(relativePath)?.delete()
    }

    /** 이 저장소 폴더 안의 경로만 다룬다 (DB 값이 이상해도 다른 파일을 건드리지 않게) */
    private fun fileOf(relativePath: String): File? =
        if (relativePath.startsWith("$dirName/") && !relativePath.contains("..")) File(filesDir, relativePath) else null

    companion object {
        private const val TAG = "EncryptedPhotoFiles"

        /** 오운완 · 운동 방법 · 식사 사진이 함께 쓰는 Keystore 키 */
        const val KEY_ALIAS = "my_health_photo_key"

        fun checkOwnerId(ownerId: String) {
            require(ownerId.isNotBlank() && !ownerId.contains('/') && !ownerId.contains("..")) { "잘못된 owner id" }
        }
    }
}
