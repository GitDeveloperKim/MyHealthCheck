package com.example.myapplication01.data.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.security.ByteCipher
import com.example.myapplication01.data.security.KeystoreAes
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException

/**
 * 내 운동의 방법 사진 저장소 (README 2차 기획 C-2 · C-5).
 *
 * 저장 위치: 앱 내부 저장소(Context.filesDir) 아래
 * ```
 * exercise_photos/{owner_id}/{exercise_id}_{step_no}.jpg.enc
 * ```
 * - 오운완 사진([PhotoStore])과 같은 방식: 갤러리 원본을 복사 · 크기 줄이기 · AES-256-GCM 암호화(Keystore 키), 백업 제외.
 * - DB(exercise_step.photo_path)에는 이 상대 경로만 저장한다.
 *
 * 모든 함수는 파일을 다루므로 메인 스레드가 아닌 곳에서 부른다.
 */
class ExercisePhotoStore(
    private val filesDir: File,
    private val cipher: ByteCipher,
) {

    /** 갤러리에서 고른 사진을 그 운동 · 단계의 사진으로 저장(있으면 교체). 저장한 상대 경로, 실패하면 null */
    fun saveFromUri(resolver: ContentResolver, uri: Uri, ownerId: String, exerciseId: Long, stepNo: Int): String? {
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
            save(bitmap, ownerId, exerciseId, stepNo)
        } finally {
            bitmap.recycle()
        }
    }

    /** JPEG 압축 → 암호화 → 임시 파일에 쓴 뒤 바꿔치기. 상대 경로를 돌려준다 */
    fun save(bitmap: Bitmap, ownerId: String, exerciseId: Long, stepNo: Int): String {
        val relativePath = relativePath(ownerId, exerciseId, stepNo)
        val file = File(filesDir, relativePath)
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
        if (relativePath.startsWith("$PHOTO_DIR/") && !relativePath.contains("..")) File(filesDir, relativePath) else null

    companion object {
        private const val TAG = "ExercisePhotoStore"
        /** 사진 폴더. 백업 제외 규칙(res/xml)에서도 이 이름을 쓴다 */
        const val PHOTO_DIR = "exercise_photos"
        /** 오운완 사진과 같은 Keystore 키 */
        private const val KEY_ALIAS = "my_health_photo_key"

        /** exercise_photos/{owner_id}/{exercise_id}_{step_no}.jpg.enc */
        fun relativePath(ownerId: String, exerciseId: Long, stepNo: Int): String {
            require(ownerId.isNotBlank() && !ownerId.contains('/') && !ownerId.contains("..")) { "잘못된 owner id" }
            require(exerciseId > 0 && stepNo in 1..MAX_STEPS) { "잘못된 운동 · 단계: $exerciseId / $stepNo" }
            return "$PHOTO_DIR/$ownerId/${exerciseId}_$stepNo.jpg.enc"
        }

        /** 운동 방법 단계 최대 수 */
        const val MAX_STEPS = 3

        @Volatile
        private var instance: ExercisePhotoStore? = null

        fun get(context: Context): ExercisePhotoStore =
            instance ?: synchronized(this) {
                instance ?: ExercisePhotoStore(context.applicationContext.filesDir, KeystoreAes(KEY_ALIAS)).also { instance = it }
            }

        /** 테스트에서 Keystore 대신 가짜 암호화를 쓰는 저장소로 바꿔 끼운다 (null 이면 원래대로) */
        @VisibleForTesting
        fun setInstanceForTesting(store: ExercisePhotoStore?) {
            synchronized(this) { instance = store }
        }
    }
}
