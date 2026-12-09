package com.example.myapplication01.ui.body

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.content.Context
import android.graphics.Typeface
import android.text.SpannableString
import android.text.Spanned
import android.text.style.StyleSpan
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.data.load.Recommendation

/**
 * 프로필의 부하 요약 · 오늘의 추천 문구 (트레이너 말투). 문구는 strings.xml (기기 언어).
 * 한국어 조사(은/는, 을/를)가 앞 글자의 받침에 따라 바뀌므로 여기서 맞춰 문구에 넘긴다 (영어 문구는 쓰지 않음).
 */
object TrainerMessages {

    /** "가슴 2일 연속 🟠 · 팔 어제 🟡" — 연속 일수가 긴 부위부터. 없으면 null */
    fun loadSummary(context: Context, streaks: Map<ExerciseCategory, Int>): String? {
        val loaded = streaks.filterValues { it > 0 }
        if (loaded.isEmpty()) return null
        return loaded.entries
            .sortedWith(compareByDescending<Map.Entry<ExerciseCategory, Int>> { it.value }.thenBy { it.key.ordinal })
            .joinToString(" · ") { (category, streak) ->
                val days = if (streak == 1) context.getString(R.string.trainer_yesterday)
                else context.resources.getQuantityString(R.plurals.trainer_streak, streak, streak)
                "${category.label(context)} $days ${emoji(LoadLevel.of(streak))}"
            }
    }

    /** "오늘 운동: 가슴 · 팔" — 부위 순서는 가슴 등 다리 팔 배. 없으면 null */
    fun todaySummary(context: Context, trainedToday: Set<ExerciseCategory>): String? {
        if (trainedToday.isEmpty()) return null
        return context.getString(
            R.string.trainer_today,
            trainedToday.sortedBy { it.ordinal }.joinToString(" · ") { it.label(context) },
        )
    }

    /**
     * 추천 문구. 운동 이름은 굵게.
     * 예) "가슴은 2일 연속 운동해서 회복이 필요해요.\n오늘은 데드리프트를 추천합니다."
     *     "가슴은 2일 연속, 다리는 3일 연속 운동해서 회복이 필요해요.\n…"
     */
    fun recommendation(context: Context, rec: Recommendation): CharSequence {
        val lines = mutableListOf<String>()
        if (rec.needRest.isNotEmpty()) {
            val items = rec.needRest.entries.sortedBy { it.key.ordinal }.joinToString(", ") { (category, streak) ->
                val label = category.label(context)
                context.getString(R.string.trainer_need_rest_item, label, topic(context, label), streak)
            }
            lines += context.getString(R.string.trainer_need_rest, items)
        }
        val exercise = rec.exercise
        val name = exercise?.name?.let { DefaultExerciseGuides.displayName(context, it) }
        lines += if (name == null) context.getString(R.string.trainer_enough)
        else context.getString(R.string.trainer_recommend, name, objectParticle(context, name))
        val text = SpannableString(lines.joinToString("\n"))
        if (name != null) {
            val start = text.lastIndexOf(name)
            if (start >= 0) text.setSpan(StyleSpan(Typeface.BOLD), start, start + name.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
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

    /** 문자열에 넣을 조사. 조사가 없는 언어(영어 · R.bool.korean_particles = false)에서는 빈 문자열 */
    fun topic(context: Context, word: String): String =
        if (context.resources.getBoolean(R.bool.korean_particles)) topic(word) else ""

    fun objectParticle(context: Context, word: String): String =
        if (context.resources.getBoolean(R.bool.korean_particles)) objectParticle(word) else ""

    /** 마지막 글자가 받침 있는 한글인지 (한글이 아니면 받침 없음으로 본다) */
    fun hasFinalConsonant(word: String): Boolean {
        val last = word.trimEnd().lastOrNull() ?: return false
        if (last !in '가'..'힣') return false
        return (last - '가') % 28 != 0
    }
}
