package com.example.myapplication01.ui.body

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.Spanned
import android.text.style.StyleSpan
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.data.load.Recommendation

/**
 * 프로필의 부하 요약 · 오늘의 추천 문구 (트레이너 말투).
 * 한국어 조사(은/는, 을/를)가 앞 글자의 받침에 따라 바뀌므로 여기서 맞춘다.
 */
object TrainerMessages {

    /** "가슴 2일 연속 🟠 · 팔 어제 🟡" — 연속 일수가 긴 부위부터. 없으면 null */
    fun loadSummary(streaks: Map<ExerciseCategory, Int>): String? {
        val loaded = streaks.filterValues { it > 0 }
        if (loaded.isEmpty()) return null
        return loaded.entries
            .sortedWith(compareByDescending<Map.Entry<ExerciseCategory, Int>> { it.value }.thenBy { it.key.ordinal })
            .joinToString(" · ") { (category, streak) ->
                val days = if (streak == 1) "어제" else "${streak}일 연속"
                "${category.label} $days ${emoji(LoadLevel.of(streak))}"
            }
    }

    /** "오늘 운동: 가슴 · 팔" — 부위 순서는 가슴 등 다리 팔 배. 없으면 null */
    fun todaySummary(trainedToday: Set<ExerciseCategory>): String? {
        if (trainedToday.isEmpty()) return null
        return "오늘 운동: " + trainedToday.sortedBy { it.ordinal }.joinToString(" · ") { it.label }
    }

    /**
     * 추천 문구. 운동 이름은 굵게.
     * 예) "가슴은 2일 연속 운동해서 회복이 필요해요.\n오늘은 데드리프트를 추천합니다."
     *     "가슴은 2일 연속, 다리는 3일 연속 운동해서 회복이 필요해요.\n…"
     */
    fun recommendation(rec: Recommendation): CharSequence {
        val text = SpannableStringBuilder()
        if (rec.needRest.isNotEmpty()) {
            rec.needRest.entries.sortedBy { it.key.ordinal }.forEachIndexed { i, (category, streak) ->
                if (i > 0) text.append(", ")
                text.append(category.label).append(topic(category.label)).append(" ${streak}일 연속")
            }
            text.append(" 운동해서 회복이 필요해요.\n")
        }
        val exercise = rec.exercise
        if (exercise == null) {
            text.append("오늘은 충분히 운동했어요. 푹 쉬세요!")
        } else {
            text.append("오늘은 ")
            val start = text.length
            text.append(exercise.name)
            text.setSpan(StyleSpan(Typeface.BOLD), start, text.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
            text.append(objectParticle(exercise.name)).append(" 추천합니다.")
        }
        return text
    }

    fun emoji(level: LoadLevel): String = when (level) {
        LoadLevel.YELLOW -> "🟡"
        LoadLevel.ORANGE -> "🟠"
        LoadLevel.RED -> "🔴"
        LoadLevel.NONE -> ""
    }

    /** 은/는 */
    fun topic(word: String): String = if (hasFinalConsonant(word)) "은" else "는"

    /** 을/를 */
    fun objectParticle(word: String): String = if (hasFinalConsonant(word)) "을" else "를"

    /** 마지막 글자가 받침 있는 한글인지 (한글이 아니면 받침 없음으로 본다) */
    fun hasFinalConsonant(word: String): Boolean {
        val last = word.trimEnd().lastOrNull() ?: return false
        if (last !in '가'..'힣') return false
        return (last - '가') % 28 != 0
    }
}
