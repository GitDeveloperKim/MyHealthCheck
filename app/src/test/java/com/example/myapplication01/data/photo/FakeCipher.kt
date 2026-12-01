package com.example.myapplication01.data.photo

import com.example.myapplication01.data.security.ByteCipher
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * 테스트용 암호화: Android Keystore 대신 메모리에 둔 AES-256-GCM 키.
 * 실제 앱([com.example.myapplication01.data.security.KeystoreAes])과 같은 형식(IV 12바이트 + 암호문)을 쓴다.
 */
class FakeCipher(private val key: SecretKey = newKey()) : ByteCipher {

    override fun encrypt(plain: ByteArray): ByteArray {
        val iv = ByteArray(12).also { SecureRandom().nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding").apply { init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv)) }
        return iv + cipher.doFinal(plain)
    }

    override fun decrypt(ivAndCiphertext: ByteArray): ByteArray {
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            .apply { init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, ivAndCiphertext, 0, 12)) }
        return cipher.doFinal(ivAndCiphertext, 12, ivAndCiphertext.size - 12)
    }

    companion object {
        fun newKey(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
    }
}
