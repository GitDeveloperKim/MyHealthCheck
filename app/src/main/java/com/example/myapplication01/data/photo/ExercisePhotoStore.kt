package com.example.myapplication01.data.photo

import android.content.ContentResolver
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.security.ByteCipher
import com.example.myapplication01.data.security.KeystoreAes
import java.io.File

/**
 * 내 운동의 방법 사진 저장소 (README 2차 기획 C-2 · C-5).
 *
 * 저장 위치: 앱 내부 저장소(Context.filesDir) 아래
 * ```
 * exercise_photos/{owner_id}/{exercise_id}_{step_no}.jpg.enc
 * ```
 * - 오운완 사진([PhotoStore])과 같은 방식: 갤러리 원본을 복사 · 크기 줄이기 · AES-256-GCM 암호화(Keystore 키), 백업 제외.
 * - DB(exercise_step.photo_path)에는 이 상대 경로만 저장한다.
 */
class ExercisePhotoStore(filesDir: File, cipher: ByteCipher) : EncryptedPhotoFiles(filesDir, cipher, PHOTO_DIR) {

    /** 갤러리에서 고른 사진을 그 운동 · 단계의 사진으로 저장(있으면 교체). 저장한 상대 경로, 실패하면 null */
    fun saveFromUri(resolver: ContentResolver, uri: Uri, ownerId: String, exerciseId: Long, stepNo: Int): String? =
        saveUriAt(resolver, uri, relativePath(ownerId, exerciseId, stepNo))

    /** JPEG 압축 → 암호화 → 임시 파일에 쓴 뒤 바꿔치기. 상대 경로를 돌려준다 */
    fun save(bitmap: Bitmap, ownerId: String, exerciseId: Long, stepNo: Int): String =
        saveAt(bitmap, relativePath(ownerId, exerciseId, stepNo))

    companion object {
        /** 사진 폴더. 백업 제외 규칙(res/xml)에서도 이 이름을 쓴다 */
        const val PHOTO_DIR = "exercise_photos"

        /** exercise_photos/{owner_id}/{exercise_id}_{step_no}.jpg.enc */
        fun relativePath(ownerId: String, exerciseId: Long, stepNo: Int): String {
            checkOwnerId(ownerId)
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
