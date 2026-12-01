package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutRecordDao {

    @Insert
    suspend fun insert(record: WorkoutRecordEntity): Long

    /** 그날의 기록, 운동한 시간 순서대로 (기록 화면 / Calendar 에서 연 날짜) */
    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date = :date ORDER BY started_at, id")
    fun observeByDate(ownerId: String, date: String): Flow<List<WorkoutRecordEntity>>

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

    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date = :date ORDER BY started_at, id")
    suspend fun getByDate(ownerId: String, date: String): List<WorkoutRecordEntity>
}
