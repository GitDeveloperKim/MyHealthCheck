package com.example.myapplication01.data.security

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/** 바이트 암호화/복호화. 실제 앱은 [KeystoreAes], 테스트는 가짜 구현을 쓴다 */
interface ByteCipher {
    /** 결과 = IV(12바이트) + 암호문 */
    fun encrypt(plain: ByteArray): ByteArray
    fun decrypt(ivAndCiphertext: ByteArray): ByteArray
}

/**
 * Android Keystore 의 AES-256-GCM 키로 암호화한다 (README 기획안 8장).
 * 키는 [alias] 별로 처음 쓸 때 만들어지고, 기기 밖으로 꺼낼 수 없으며 백업되지 않는다.
 * (Jetpack Security 는 지원 중단(deprecated)이라 Keystore 를 직접 사용)
 */
class KeystoreAes(private val alias: String) : ByteCipher {

    override fun encrypt(plain: ByteArray): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION).apply { init(Cipher.ENCRYPT_MODE, existingKey() ?: generateKey()) }
        val iv = cipher.iv
        check(iv.size == IV_BYTES)
        return iv + cipher.doFinal(plain)
    }

    /** 키가 없거나(분실) 데이터가 변조됐으면 [java.security.GeneralSecurityException] */
    override fun decrypt(ivAndCiphertext: ByteArray): ByteArray {
        val key = existingKey() ?: throw java.security.KeyException("Keystore 키 없음: $alias")
        return Cipher.getInstance(TRANSFORMATION).run {
            init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, ivAndCiphertext, 0, IV_BYTES))
            doFinal(ivAndCiphertext, IV_BYTES, ivAndCiphertext.size - IV_BYTES)
        }
    }

    fun hasKey(): Boolean = existingKey() != null

    private fun existingKey(): SecretKey? {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        return (keyStore.getEntry(alias, null) as? KeyStore.SecretKeyEntry)?.secretKey
    }

    private fun generateKey(): SecretKey =
        KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE).run {
            init(
                KeyGenParameterSpec.Builder(alias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                    .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                    .setKeySize(256)
                    .build()
            )
            generateKey()
        }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
        private const val IV_BYTES = 12
    }
}
