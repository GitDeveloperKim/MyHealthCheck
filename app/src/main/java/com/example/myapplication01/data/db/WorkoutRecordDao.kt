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

    @Query("SELECT * FROM workout_record WHERE owner_id = :ownerId AND date = :date ORDER BY started_at, id")
    suspend fun getByDate(ownerId: String, date: String): List<WorkoutRecordEntity>
}
