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
 * 식사 사진 저장소 (README 2차 기획 D-1 · D-4). 식사 하나에 사진 1장.
 *
 * 저장 위치: 앱 내부 저장소(Context.filesDir) 아래
 * ```
 * meal_photos/{owner_id}/{date}_{meal_id}.jpg.enc
 * ```
 * 오운완 · 운동 방법 사진과 같은 Keystore 키 · AES-256-GCM 암호화, 백업 제외.
 */
class MealPhotoStore(filesDir: File, cipher: ByteCipher) : EncryptedPhotoFiles(filesDir, cipher, PHOTO_DIR) {

    fun saveFromUri(resolver: ContentResolver, uri: Uri, ownerId: String, date: String, mealId: Long): String? =
        saveUriAt(resolver, uri, relativePath(ownerId, date, mealId))

    fun save(bitmap: Bitmap, ownerId: String, date: String, mealId: Long): String =
        saveAt(bitmap, relativePath(ownerId, date, mealId))

    companion object {
        /** 사진 폴더. 백업 제외 규칙(res/xml)에서도 이 이름을 쓴다 */
        const val PHOTO_DIR = "meal_photos"

        private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

        /** meal_photos/{owner_id}/{date}_{meal_id}.jpg.enc */
        fun relativePath(ownerId: String, date: String, mealId: Long): String {
            checkOwnerId(ownerId)
            require(DATE.matches(date) && mealId > 0) { "잘못된 날짜 · 식사: $date / $mealId" }
            return "$PHOTO_DIR/$ownerId/${date}_$mealId.jpg.enc"
        }

        @Volatile
        private var instance: MealPhotoStore? = null

        fun get(context: Context): MealPhotoStore =
            instance ?: synchronized(this) {
                instance ?: MealPhotoStore(context.applicationContext.filesDir, KeystoreAes(KEY_ALIAS)).also { instance = it }
            }

        /** 테스트에서 Keystore 대신 가짜 암호화를 쓰는 저장소로 바꿔 끼운다 (null 이면 원래대로) */
        @VisibleForTesting
        fun setInstanceForTesting(store: MealPhotoStore?) {
            synchronized(this) { instance = store }
        }
    }
}
