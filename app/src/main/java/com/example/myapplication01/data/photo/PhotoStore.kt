package com.example.myapplication01.data.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.DailyPhotoDao
import com.example.myapplication01.data.db.DailyPhotoEntity
import com.example.myapplication01.data.security.ByteCipher
import com.example.myapplication01.data.security.KeystoreAes
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * 오늘의 오운완 사진 저장소 — 계정당 하루 1장 (README 기획안 6~8장).
 *
 * 저장 위치: 앱 내부 저장소(Context.filesDir) 아래
 * ```
 * workout_photos/{owner_id}/{yyyy-MM-dd}.jpg.enc
 * ```
 * - 갤러리 원본 주소(URI)는 시간이 지나면 접근 권한이 사라질 수 있어 반드시 복사해서 저장한다.
 * - 신체 사진이므로 파일을 AES-256-GCM 으로 암호화한다 (키는 Android Keystore).
 * - 다른 앱은 접근할 수 없고, 앱을 지우면 함께 지워진다. 백업에서도 제외된다(res/xml).
 *
 * 모든 함수는 파일 · DB 를 다루므로 메인 스레드가 아닌 곳에서 부른다.
 */
class PhotoStore(
    private val filesDir: File,
    private val cipher: ByteCipher,
    private val dao: DailyPhotoDao,
    private val now: () -> Long = System::currentTimeMillis,
) {

    /** 갤러리에서 고른 사진을 그날의 사진으로 저장(같은 날이면 교체). 실패하면 false */
    suspend fun saveFromUri(resolver: ContentResolver, uri: Uri, ownerId: String, date: String): Boolean {
        val bitmap = try {
            PhotoImages.decodeForStorage(resolver, uri)
        } catch (e: IOException) {
            Log.w(TAG, "사진을 읽을 수 없습니다", e)
            null
        } catch (e: SecurityException) {
            Log.w(TAG, "사진 접근 권한이 없습니다", e)
            null
        } ?: return false
        return try {
            save(bitmap, ownerId, date)
            true
        } finally {
            bitmap.recycle()
        }
    }

    /** 사진을 JPEG 로 압축 → 암호화 → 파일에 쓰고 DB 에 경로를 기록한다 */
    suspend fun save(bitmap: Bitmap, ownerId: String, date: String) {
        val relativePath = relativePath(ownerId, date)
        val file = File(filesDir, relativePath)
        file.parentFile?.mkdirs()
        val encrypted = cipher.encrypt(PhotoImages.toJpeg(bitmap))
        // 쓰다가 앱이 꺼져도 기존 사진이 깨지지 않게 임시 파일에 쓴 뒤 바꿔치기
        val temp = File(file.parentFile, "${file.name}.tmp")
        temp.writeBytes(encrypted)
        if (!temp.renameTo(file)) {
            file.delete()
            check(temp.renameTo(file)) { "사진 파일을 저장할 수 없습니다: $relativePath" }
        }
        dao.upsert(DailyPhotoEntity(ownerId = ownerId, date = date, photoPath = relativePath, updatedAt = now()))
    }

    /** 그날의 사진을 복호화해서 읽는다. 없거나 열 수 없으면(키 분실 · 파일 손상) null */
    suspend fun load(ownerId: String, date: String): Bitmap? {
        val entity = dao.get(ownerId, date) ?: return null
        val file = File(filesDir, entity.photoPath)
        if (!file.exists()) return null
        return try {
            val jpeg = cipher.decrypt(file.readBytes())
            BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size)
        } catch (e: GeneralSecurityException) {
            Log.w(TAG, "사진을 복호화할 수 없습니다: ${entity.photoPath}", e)
            null
        } catch (e: IOException) {
            Log.w(TAG, "사진 파일을 읽을 수 없습니다: ${entity.photoPath}", e)
            null
        }
    }

    companion object {
        private const val TAG = "PhotoStore"
        /** 사진 폴더. 백업 제외 규칙(res/xml)에서도 이 이름을 쓴다 */
        const val PHOTO_DIR = "workout_photos"
        private const val KEY_ALIAS = "my_health_photo_key"

        /** filesDir 기준 상대 경로: workout_photos/{owner_id}/{yyyy-MM-dd}.jpg.enc */
        fun relativePath(ownerId: String, date: String): String {
            require(ownerId.isNotBlank() && !ownerId.contains('/') && !ownerId.contains("..")) { "잘못된 owner id" }
            require(Regex("""\d{4}-\d{2}-\d{2}""").matches(date)) { "잘못된 날짜: $date" }
            return "$PHOTO_DIR/$ownerId/$date.jpg.enc"
        }

        @Volatile
        private var instance: PhotoStore? = null

        fun get(context: Context): PhotoStore =
            instance ?: synchronized(this) {
                instance ?: context.applicationContext.let { app ->
                    PhotoStore(app.filesDir, KeystoreAes(KEY_ALIAS), AppDatabase.getInstance(app).dailyPhotoDao())
                }.also { instance = it }
            }

        /** 테스트에서 Keystore 대신 가짜 암호화를 쓰는 저장소로 바꿔 끼운다 (null 이면 원래대로) */
        @VisibleForTesting
        fun setInstanceForTesting(store: PhotoStore?) {
            synchronized(this) { instance = store }
        }
    }
}
