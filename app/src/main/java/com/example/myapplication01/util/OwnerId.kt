package com.example.myapplication01.util

import android.content.Context
import java.security.MessageDigest

/**
 * 계정 구분용 id = 이메일의 SHA-256 (README 기획안 6~8장의 owner_id).
 * DB 행이나 사진 폴더 이름에 이메일을 그대로 쓰지 않기 위해 사용한다.
 */
object OwnerId {

    /** 대소문자 · 앞뒤 공백이 달라도 같은 계정이면 같은 값 (64자리 16진수) */
    fun of(email: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(email.trim().lowercase().toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** 지금 로그인한 계정의 owner id. 로그인 전이면 null */
    fun current(context: Context): String? = PreferenceManager.getEmail(context)?.let(::of)
}
