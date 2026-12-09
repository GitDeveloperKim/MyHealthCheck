package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutRecordDao {

    @Insert
    suspend fun insert(record: WorkoutRecordEntity): Long

    /** 기록 하나 지우기 (기록 보기에서 길게 눌러). 다른 계정의 기록은 지우지 않는다. @return 지운 행 수 */
    @Query("DELETE FROM workout_record WHERE id = :id AND owner_id = :ownerId")
    suspend fun delete(ownerId: String, id: Long): Int

    /**
     * 기록의 양 고치기 (기록 보기에서 눌러): 세트 · 횟수 · 무게, 유산소는 운동 시간.
     * 운동 이름 · 날짜 · 시각은 그대로. 다른 계정의 기록은 고치지 않는다. @return 고친 행 수
     */
    @Query(
        """
        UPDATE workout_record SET sets = :sets, reps = :reps, weight_kg = :weightKg, exercise_ms = :exerciseMs
        WHERE id = :id AND owner_id = :ownerId
        """
    )
    suspend fun updateAmount(ownerId: String, id: Long, sets: Int, reps: Int, weightKg: Double?, exerciseMs: Long): Int

    /** 그날의 기록, 운동한 시간 순서대로 (기록 화면 / Calendar 에서 연 날짜) */
    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date = :date ORDER BY started_at, id")
    fun observeByDate(ownerId: String, date: String): Flow<List<WorkoutRecordEntity>>

    /** 기간(from~to) 안의 운동 기록 — Graph 식단 그래프의 운동 소모 kcal */
    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date BETWEEN :from AND :to ORDER BY date, started_at")
    fun observeBetween(ownerId: String, from: String, to: String): Flow<List<WorkoutRecordEntity>>

    /** 기간(from~to, yyyy-MM-dd) 안에서 운동 기록이 있는 날짜 — Calendar 탭 표시용 */
    @Query("SELECT DISTINCT date FROM workout_record WHERE owner_id = :ownerId AND date BETWEEN :from AND :to ORDER BY date")
    fun observeDatesBetween(ownerId: String, from: String, to: String): Flow<List<String>>

    /** 기간 안에서 날짜 · 부위별 완료 세트 수 합계 — Graph 탭용 (벤치프레스 3세트 = 가슴 3회) */
    @Query(
        """
        SELECT date, category, SUM(sets) AS sets FROM workout_record
        WHERE owner_id = :ownerId AND date BETWEEN :from AND :to
        GROUP BY date, category
        ORDER BY date
        """
    )
    fun observeCategorySets(ownerId: String, from: String, to: String): Flow<List<CategorySetsRow>>

    /** from(yyyy-MM-dd) 이후 부위별로 운동한 날 — 프로필 부하 표시용 */
    @Query("SELECT DISTINCT date, category FROM workout_record WHERE owner_id = :ownerId AND date >= :from ORDER BY date")
    fun observeTrainedDaysSince(ownerId: String, from: String): Flow<List<CategoryDateRow>>

    /** 부위별 마지막으로 운동한 날 — 오늘의 추천 운동용 */
    @Query("SELECT category, MAX(date) AS last_date FROM workout_record WHERE owner_id = :ownerId GROUP BY category")
    fun observeLastTrained(ownerId: String): Flow<List<CategoryLastDateRow>>

    /** 그 운동의 기록, 최근 것부터 — 운동 설명 화면 "내 기록"용 */
    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND exercise_id = :exerciseId ORDER BY started_at DESC, id DESC")
    suspend fun getByExercise(ownerId: String, exerciseId: Long): List<WorkoutRecordEntity>

    /** 운동별 마지막 기록의 무게 · 운동 시간 — 운동 목록 입력칸을 지난번 값으로 채운다 */
    @Query(
        """
        SELECT exercise_id, weight_kg, exercise_ms FROM workout_record r
        WHERE owner_id = :ownerId AND exercise_id IS NOT NULL
          AND id = (SELECT id FROM workout_record WHERE owner_id = :ownerId AND exercise_id = r.exercise_id
                    ORDER BY started_at DESC, id DESC LIMIT 1)
        """
    )
    fun observeLastSessions(ownerId: String): Flow<List<LastSessionRow>>

    /** 마지막으로 운동한 날 (기록이 없으면 null) — 운동 알림용 */
    @Query("SELECT MAX(date) FROM workout_record WHERE owner_id = :ownerId")
    suspend fun getLastWorkoutDate(ownerId: String): String?

    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date = :date ORDER BY started_at, id")
    suspend fun getByDate(ownerId: String, date: String): List<WorkoutRecordEntity>
}
