package com.example.myapplication01.ui.exercise

import android.net.Uri
import java.net.URLEncoder

/**
 * 운동 영상 링크 (README 2차 기획 C-3).
 * - 앱은 영상을 저장하거나 앱 안에서 재생하지 않고, 링크만 연다(유튜브 앱 · 브라우저).
 * - 특정 영상 주소는 지워지거나 비공개가 되면 깨지므로, 기본은 **유튜브 검색 링크**(깨지지 않음).
 *   사용자가 넣은 링크가 있으면 그 링크를 먼저 연다.
 */
object VideoLinks {

    const val MAX_LENGTH = 300

    /** 유튜브 검색 결과. 검색어는 화면에서 만든다 ("벤치프레스 운동 자세" — R.string.video_search_query) */
    fun searchUrl(query: String): String =
        "https://www.youtube.com/results?search_query=" + URLEncoder.encode(query, "UTF-8")

    /** 사용자가 넣은 링크를 다듬어서 돌려준다. 빈칸이면 null(검색 링크 사용), 잘못된 주소면 [Invalid] */
    fun normalize(input: String?): Result {
        val text = input?.trim().orEmpty()
        if (text.isEmpty()) return Result.Empty
        if (text.length > MAX_LENGTH || text.any { it.isWhitespace() }) return Result.Invalid
        // 주소창처럼 "youtu.be/..." 만 넣어도 되게 https:// 를 붙여 준다
        val withScheme = if (Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://").containsMatchIn(text)) text else "https://$text"
        val uri = Uri.parse(withScheme)
        val scheme = uri.scheme?.lowercase()
        // http / https 만 허용 — 다른 앱을 여는 이상한 주소(intent:, file: 등) 차단
        if (scheme != "http" && scheme != "https") return Result.Invalid
        val host = uri.host.orEmpty()
        if (host.isEmpty() || !host.contains('.')) return Result.Invalid
        return Result.Valid(withScheme)
    }

    /** 영상 보기 버튼이 열 주소: 넣은 링크 → 없으면 검색 */
    fun urlToOpen(searchQuery: String, savedUrl: String?): String =
        (normalize(savedUrl) as? Result.Valid)?.url ?: searchUrl(searchQuery)

    sealed class Result {
        object Empty : Result()
        object Invalid : Result()
        data class Valid(val url: String) : Result()
    }
}
