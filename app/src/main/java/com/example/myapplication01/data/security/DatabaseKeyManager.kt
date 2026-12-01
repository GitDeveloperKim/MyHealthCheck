package com.example.myapplication01.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * SQLCipher DB 암호(passphrase) 관리 (README 기획안 8장).
 *
 * - DB 암호는 무작위 32바이트. 평문으로 저장하지 않는다.
 * - 대신 Android Keystore 의 AES-256-GCM 키로 암호화해서 SharedPreferences 에 보관한다.
 *   Keystore 키는 기기 밖으로 꺼낼 수 없고 백업되지 않는다.
 * - Jetpack Security(EncryptedSharedPreferences 등)는 지원 중단(deprecated)이라 Keystore 를 직접 쓴다.
 */
class DatabaseKeyManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    /** 저장된 DB 암호가 있는지 */
    fun hasPassphrase(): Boolean = prefs.contains(KEY_CIPHERTEXT) && prefs.contains(KEY_IV)

    /**
     * 저장된 DB 암호를 복호화해서 돌려준다.
     * 저장된 게 없거나, Keystore 키가 사라져 복호화할 수 없으면 null
     * (예: 백업으로 암호문만 다른 기기에 복원된 경우).
     */
    fun loadPassphrase(): ByteArray? {
        val ciphertext = prefs.getString(KEY_CIPHERTEXT, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        val iv = prefs.getString(KEY_IV, null)?.let { Base64.decode(it, Base64.NO_WRAP) } ?: return null
        return try {
            val key = existingKey() ?: return null
            Cipher.getInstance(TRANSFORMATION).run {
                init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
                doFinal(ciphertext)
            }
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    /** 새 DB 암호를 만들어 Keystore 키로 암호화해 저장하고, 평문 암호를 돌려준다 */
    fun createPassphrase(): ByteArray {
        val passphrase = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, existingKey() ?: generateKey()) }
        val ciphertext = cipher.doFinal(passphrase)
        prefs.edit()
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(ciphertext, Base64.NO_WRAP))
            .putString(KEY_IV, Base64.encodeToString(cipher.iv, Base64.NO_WRAP))
            .commit() // 암호를 잃으면 DB 를 못 여므로 즉시 기록
        return passphrase
    }

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(KEY_ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun generateKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }

    companion object {
        /** 백업 제외 규칙(res/xml/backup_rules.xml, data_extraction_rules.xml)에서도 이 이름을 쓴다 */
        const val PREFS_NAME = "secure_db_key"
        private const val KEY_CIPHERTEXT = "db_passphrase"
        private const val KEY_IV = "db_passphrase_iv"
        private const val KEY_ALIAS = "my_health_db_key"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val PASSPHRASE_BYTES = 32
    }
}
