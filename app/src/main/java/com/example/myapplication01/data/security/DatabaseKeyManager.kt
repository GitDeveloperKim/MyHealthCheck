package com.example.myapplication01.data.security

import android.content.Context
import android.util.Base64
import java.security.GeneralSecurityException
import java.security.SecureRandom

/**
 * SQLCipher DB 암호(passphrase) 관리 (README 기획안 8장).
 *
 * - DB 암호는 무작위 32바이트. 평문으로 저장하지 않는다.
 * - 대신 Android Keystore 의 AES-256-GCM 키([KeystoreAes])로 암호화해서 SharedPreferences 에 보관한다.
 *   Keystore 키는 기기 밖으로 꺼낼 수 없고 백업되지 않는다.
 */
class DatabaseKeyManager(context: Context) {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val keystore = KeystoreAes(KEY_ALIAS)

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
            keystore.decrypt(iv + ciphertext)
        } catch (e: GeneralSecurityException) {
            null
        }
    }

    /** 새 DB 암호를 만들어 Keystore 키로 암호화해 저장하고, 평문 암호를 돌려준다 */
    fun createPassphrase(): ByteArray {
        val passphrase = ByteArray(PASSPHRASE_BYTES).also { SecureRandom().nextBytes(it) }
        val ivAndCiphertext = keystore.encrypt(passphrase)
        prefs.edit()
            .putString(KEY_IV, Base64.encodeToString(ivAndCiphertext.copyOfRange(0, IV_BYTES), Base64.NO_WRAP))
            .putString(KEY_CIPHERTEXT, Base64.encodeToString(ivAndCiphertext.copyOfRange(IV_BYTES, ivAndCiphertext.size), Base64.NO_WRAP))
            .commit() // 암호를 잃으면 DB 를 못 여므로 즉시 기록
        return passphrase
    }

    companion object {
        /** 백업 제외 규칙(res/xml/backup_rules.xml, data_extraction_rules.xml)에서도 이 이름을 쓴다 */
        const val PREFS_NAME = "secure_db_key"
        private const val KEY_CIPHERTEXT = "db_passphrase"
        private const val KEY_IV = "db_passphrase_iv"
        private const val KEY_ALIAS = "my_health_db_key"
        private const val PASSPHRASE_BYTES = 32
        private const val IV_BYTES = 12
    }
}
