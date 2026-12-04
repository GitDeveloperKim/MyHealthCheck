package com.example.myapplication01.ui.exercise

import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import kotlin.math.roundToInt

/**
 * 운동별 최고 기록 (이미 있는 workout_record 로 계산, 따로 저장하지 않는다)
 *
 * - 무게를 넣은 근력: 가장 무거운 무게(같은 무게면 횟수가 많은 쪽) · 한 번에 가장 큰 볼륨(세트 × 횟수 × 무게)
 * - 맨몸 근력: 한 세트 최다 횟수
 * - 유산소: 가장 오래 한 시간(분)
 */
object PersonalBest {

    private fun isCardio(r: WorkoutRecordEntity) = r.category == ExerciseCategory.CARDIO
    private fun minutes(r: WorkoutRecordEntity) = (r.exerciseMs / 60_000.0).roundToInt()

    /** 무게 비교: 무거운 쪽, 같으면 횟수가 많은 쪽 */
    private val byWeight = compareBy<WorkoutRecordEntity> { it.weightKg }.thenBy { it.reps }

    private fun heaviest(records: List<WorkoutRecordEntity>) = records.filter { it.weightKg != null }.maxWithOrNull(byWeight)
    private fun biggestVolume(records: List<WorkoutRecordEntity>) = records.mapNotNull { it.volumeKg }.maxOrNull()
    private fun mostReps(records: List<WorkoutRecordEntity>) = records.filter { it.weightKg == null }.maxOfOrNull { it.reps }

    private fun weightText(r: WorkoutRecordEntity) = "${WorkoutInputs.formatKg(r.weightKg!!)}kg × ${r.reps}회"

    /**
     * 운동 설명 화면 "내 기록" 아래 한 줄.
     * 예) "최고: 62.5kg × 10회 · 볼륨 1,875kg", "최고: 한 세트 20회", "최고: 45분". 기록이 없으면 null
     */
    fun summary(records: List<WorkoutRecordEntity>): String? {
        if (records.isEmpty()) return null
        val parts = if (records.all(::isCardio)) {
            listOf("${records.maxOf(::minutes)}분")
        } else {
            val strength = records.filterNot(::isCardio)
            listOfNotNull(
                heaviest(strength)?.let(::weightText),
                biggestVolume(strength)?.let { "볼륨 ${WorkoutInputs.formatVolume(it)}kg" },
                mostReps(strength)?.takeIf { it > 0 }?.let { "한 세트 ${it}회" },
            )
        }
        return if (parts.isEmpty()) null else "최고: " + parts.joinToString(" · ")
    }

    /**
     * 방금 끝낸 기록이 지난 기록들을 넘었으면 축하 문구, 아니면 null.
     * 처음 하는 운동(비교할 지난 기록이 없음)은 축하하지 않는다.
     */
    fun beaten(previous: List<WorkoutRecordEntity>, record: WorkoutRecordEntity): String? {
        if (isCardio(record)) {
            val best = previous.filter(::isCardio).maxOfOrNull(::minutes) ?: return null
            return if (minutes(record) > best) "🏆 최고 기록! ${minutes(record)}분" else null
        }
        val strength = previous.filterNot(::isCardio)
        if (record.weightKg != null) {
            val heaviest = heaviest(strength) ?: return null
            if (byWeight.compare(record, heaviest) > 0) return "🏆 최고 기록! ${weightText(record)}"
            val volume = biggestVolume(strength)
            val now = record.volumeKg!!
            return if (volume != null && now > volume) "🏆 최고 볼륨! ${WorkoutInputs.formatVolume(now)}kg" else null
        }
        val best = mostReps(strength) ?: return null
        return if (record.reps > best) "🏆 최고 기록! 한 세트 ${record.reps}회" else null
    }
}
