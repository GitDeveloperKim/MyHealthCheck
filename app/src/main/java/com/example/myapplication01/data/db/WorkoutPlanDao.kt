package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface WorkoutPlanDao {

    /** 그 날의 계획 (넣은 순서) */
    @Query("SELECT * FROM workout_plan WHERE owner_id = :ownerId AND date = :date ORDER BY id")
    fun observeDay(ownerId: String, date: String): Flow<List<WorkoutPlanEntity>>

    @Query("SELECT * FROM workout_plan WHERE owner_id = :ownerId AND date = :date ORDER BY id")
    suspend fun getDay(ownerId: String, date: String): List<WorkoutPlanEntity>

    /** 기간 안에서 계획이 있는 날짜 — 달력 표시용 */
    @Query("SELECT DISTINCT date FROM workout_plan WHERE owner_id = :ownerId AND date BETWEEN :from AND :to ORDER BY date")
    fun observeDatesBetween(ownerId: String, from: String, to: String): Flow<List<String>>

    @Insert
    suspend fun insert(plan: WorkoutPlanEntity): Long

    @Query("DELETE FROM workout_plan WHERE id = :id AND owner_id = :ownerId")
    suspend fun delete(ownerId: String, id: Long)

    @Query("SELECT COUNT(*) FROM workout_plan WHERE owner_id = :ownerId AND date = :date")
    suspend fun countDay(ownerId: String, date: String): Int

    // ---------- 알림 ----------

    @Query("SELECT * FROM plan_alarm WHERE owner_id = :ownerId AND date = :date")
    fun observeAlarm(ownerId: String, date: String): Flow<PlanAlarmEntity?>

    @Query("SELECT * FROM plan_alarm WHERE owner_id = :ownerId AND date = :date")
    suspend fun getAlarm(ownerId: String, date: String): PlanAlarmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAlarm(alarm: PlanAlarmEntity)

    @Query("DELETE FROM plan_alarm WHERE owner_id = :ownerId AND date = :date")
    suspend fun deleteAlarm(ownerId: String, date: String)

    /** 오늘(from) 이후 알림들, 이른 순 — 다음에 울릴 알림 찾기 (계획이 남아 있는 날만) */
    @Query(
        """
        SELECT * FROM plan_alarm a WHERE a.owner_id = :ownerId AND a.date >= :from
          AND EXISTS (SELECT 1 FROM workout_plan p WHERE p.owner_id = a.owner_id AND p.date = a.date)
        ORDER BY a.date, a.hour, a.minute
        """
    )
    suspend fun getAlarmsFrom(ownerId: String, from: String): List<PlanAlarmEntity>
}
