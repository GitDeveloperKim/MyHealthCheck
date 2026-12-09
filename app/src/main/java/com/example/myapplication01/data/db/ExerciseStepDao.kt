package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction

@Dao
interface ExerciseStepDao {

    @Query("SELECT * FROM exercise_step WHERE exercise_id = :exerciseId ORDER BY step_no")
    suspend fun getSteps(exerciseId: Long): List<ExerciseStepEntity>

    @Insert
    suspend fun insertAll(steps: List<ExerciseStepEntity>)

    @Query("DELETE FROM exercise_step WHERE exercise_id = :exerciseId")
    suspend fun deleteFor(exerciseId: Long)

    /** 그 운동의 단계를 통째로 바꾼다 (운동 고치기) */
    @Transaction
    suspend fun replace(exerciseId: Long, steps: List<ExerciseStepEntity>) {
        deleteFor(exerciseId)
        insertAll(steps)
    }
}
