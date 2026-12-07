package com.example.myapplication01.data.diet

import com.example.myapplication01.R
import android.content.Context
import org.json.JSONObject
import kotlin.math.roundToInt

/**
 * 앱에 넣어 둔 음식 목록 (README 2차 기획 D-1 · D-4) — assets/foods_kr.json.
 * 식약처 식품영양성분 DB 대표값을 참고한 **1인분 kcal 근사값**이다. 코드(F001 …)는 기록(meal_item.food_code)에 남으므로
 * 목록을 고칠 때 기존 코드의 뜻을 바꾸지 말고 새 음식은 뒤에 새 코드로 붙인다.
 */
class FoodCatalog(val foods: List<Food>) {

    data class Food(
        val code: String,
        val name: String,
        /** 1인분 표시 (예: "1공기 (210g)") */
        val serving: String,
        /** 1인분 kcal */
        val kcal: Int,
        val group: String,
        val aliases: List<String> = emptyList(),
    ) {
        fun kcalFor(servings: Double): Int = (kcal * servings).roundToInt()
    }

    private val byCode = foods.associateBy { it.code }

    fun byCode(code: String?): Food? = code?.let(byCode::get)

    /**
     * 이름 · 다른 이름으로 찾기. 띄어쓰기는 무시하고, 초성만 넣어도 찾는다 (ㄱㅊㅉㄱ → 김치찌개).
     * 이름이 검색어로 시작하는 음식 → 이름에 들어 있는 음식 → 다른 이름이 맞는 음식 순서.
     */
    fun search(query: String, limit: Int = 50): List<Food> {
        val q = query.replace(" ", "")
        if (q.isEmpty()) return emptyList()
        val chosungOnly = q.all { it in CHOSUNG_SET }
        fun rank(food: Food): Int? {
            val name = food.name.replace(" ", "")
            val aliases = food.aliases.map { it.replace(" ", "") }
            return if (chosungOnly) {
                when {
                    chosungOf(name).startsWith(q) -> 0
                    chosungOf(name).contains(q) -> 1
                    aliases.any { chosungOf(it).contains(q) } -> 2
                    else -> null
                }
            } else {
                when {
                    name.startsWith(q, ignoreCase = true) -> 0
                    name.contains(q, ignoreCase = true) -> 1
                    aliases.any { it.contains(q, ignoreCase = true) } -> 2
                    else -> null
                }
            }
        }
        return foods.mapNotNull { f -> rank(f)?.let { f to it } }
            .sortedBy { it.second } // 같은 순위 안에서는 목록 순서 유지 (stable)
            .take(limit)
            .map { it.first }
    }

    companion object {
        const val ASSET = "foods_kr.json"

        @Volatile
        private var instance: FoodCatalog? = null

        fun get(context: Context): FoodCatalog =
            instance ?: synchronized(this) {
                instance ?: parse(context.assets.open(ASSET).use { it.readBytes().toString(Charsets.UTF_8) }).also { instance = it }
            }

        fun parse(json: String): FoodCatalog {
            val array = JSONObject(json).getJSONArray("foods")
            return FoodCatalog((0 until array.length()).map { i ->
                val o = array.getJSONObject(i)
                val aliases = o.optJSONArray("aliases")
                Food(
                    code = o.getString("code"),
                    name = o.getString("name"),
                    serving = o.getString("serving"),
                    kcal = o.getInt("kcal"),
                    group = o.getString("group"),
                    aliases = if (aliases == null) emptyList() else (0 until aliases.length()).map(aliases::getString),
                )
            })
        }

        private val CHOSUNG = charArrayOf(
            'ㄱ', 'ㄲ', 'ㄴ', 'ㄷ', 'ㄸ', 'ㄹ', 'ㅁ', 'ㅂ', 'ㅃ', 'ㅅ', 'ㅆ', 'ㅇ', 'ㅈ', 'ㅉ', 'ㅊ', 'ㅋ', 'ㅌ', 'ㅍ', 'ㅎ',
        )
        private val CHOSUNG_SET = CHOSUNG.toSet()

        /** 한글 음절은 초성으로, 나머지 글자는 그대로 (김치찌개 → ㄱㅊㅉㄱ) */
        fun chosungOf(text: String): String = buildString {
            text.forEach { c ->
                append(if (c in '가'..'힣') CHOSUNG[(c - '가') / (21 * 28)] else c)
            }
        }
    }
}

/** 인분 고르기: ½ · 1 · 1½ · 2 */
object Servings {
    val CHOICES = listOf(0.5, 1.0, 1.5, 2.0)

    /** 0.5 → "½인분", 1.0 → "1인분", 1.5 → "1½인분", 0.75 → "0.75인분" (기기 언어) */
    fun label(context: Context, servings: Double): String {
        val whole = servings.toInt()
        val half = servings - whole == 0.5
        return when {
            servings == whole.toDouble() -> context.resources.getQuantityString(R.plurals.servings_whole, whole, whole)
            half && whole == 0 -> context.getString(R.string.servings_half)
            half -> context.getString(R.string.servings_whole_half, whole)
            else -> context.getString(R.string.servings_decimal, servings.toString())
        }
    }
}
