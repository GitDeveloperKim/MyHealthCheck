package com.example.myapplication01.data.load

import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import kotlin.random.Random

/** 부위별 부하 단계 (README 기획안 5장) */
enum class LoadLevel {
    /** 어제 운동하지 않음 */
    NONE,
    /** 🟡 어제만 (1일) */
    YELLOW,
    /** 🟠 2일 연속 (어제 · 그제) */
    ORANGE,
    /** 🔴 3일 이상 연속 */
    RED;

    companion object {
        fun of(streak: Int): LoadLevel = when {
            streak >= 3 -> RED
            streak == 2 -> ORANGE
            streak == 1 -> YELLOW
            else -> NONE
        }
    }
}

/**
 * 부위별 연속 운동일 계산.
 * **어제부터** 거꾸로 하루씩, 그 부위를 운동한 날이 끊길 때까지 센다.
 * 오늘 한 운동은 세지 않는다 — "오늘 무엇을 할지" 추천하기 위해 어제까지 쌓인 부하만 본다.
 */
object TrainingLoad {

    /** trainedDates: 부위 → 그 부위를 운동한 날짜들 (yyyy-MM-dd) */
    fun streaks(trainedDates: Map<ExerciseCategory, Set<String>>, today: String): Map<ExerciseCategory, Int> =
        ExerciseCategory.BODY_PARTS.associateWith { category -> // 유산소는 몸 부위가 아니라 부하를 세지 않는다
            val dates = trainedDates[category].orEmpty()
            var streak = 0
            var day = RecordDates.plusDays(today, -1)
            while (day in dates) {
                streak++
                day = RecordDates.plusDays(day, -1)
            }
            streak
        }

    fun levels(streaks: Map<ExerciseCategory, Int>): Map<ExerciseCategory, LoadLevel> =
        streaks.mapValues { LoadLevel.of(it.value) }
}

/** 오늘의 추천 결과 */
data class Recommendation(
    /** 회복이 필요한 부위(🟠 2일 · 🔴 3일 이상 연속)와 연속 일수 — 추천에서 제외 */
    val needRest: Map<ExerciseCategory, Int>,
    /** 추천 운동. null 이면 추천할 부위가 없음 → 휴식 추천 */
    val exercise: ExerciseEntity?,
)

/**
 * 오늘의 추천 운동 (README 기획안 5장).
 * 1. 🔴 · 🟠 부위는 제외 (회복 필요)
 * 2. 오늘 이미 운동한 부위도 제외
 * 3. 남은 부위 중 마지막으로 운동한 지 가장 오래된 부위 (한 번도 안 한 부위가 가장 우선, 같으면 랜덤)
 * 4. 그 부위의 운동 중 하나를 랜덤으로 (그 부위에 운동이 없으면 다음 부위)
 * 5. 남는 부위가 없으면 휴식 추천 (exercise = null)
 */
object Recommender {

    fun recommend(
        streaks: Map<ExerciseCategory, Int>,
        lastTrained: Map<ExerciseCategory, String>,
        trainedToday: Set<ExerciseCategory>,
        exercises: List<ExerciseEntity>,
        random: Random,
    ): Recommendation {
        val needRest = streaks.filter { (category, streak) -> category.isBodyPart && streak >= 2 }
        val candidates = ExerciseCategory.BODY_PARTS // 유산소는 추천하지 않는다 (몸 부위별 회복 · 균형용 추천)
            .filter { it !in needRest && it !in trainedToday }
            // 한 번도 안 한 부위("")가 가장 앞, 그다음 오래된 날짜순. 같은 날이면 랜덤 순서
            .shuffled(random)
            .sortedBy { lastTrained[it] ?: "" }

        val byCategory = exercises.groupBy { it.category }
        for (category in candidates) {
            val options = byCategory[category].orEmpty()
            if (options.isNotEmpty()) return Recommendation(needRest, options.random(random))
        }
        return Recommendation(needRest, null)
    }

    /**
     * 같은 날 · 같은 계정이면 같은 결과가 나오도록 하는 난수 (화면에 들어올 때마다 추천이 바뀌지 않게).
     * 운동을 완료해서 후보가 바뀌면 추천도 바뀐다.
     */
    fun dailyRandom(ownerId: String, today: String): Random = Random("$ownerId|$today".hashCode())
}
