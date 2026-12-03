package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MealDao {

    /** 그날의 식사들 (Diet 화면) */
    @Transaction
    @Query("SELECT * FROM meal WHERE owner_id = :ownerId AND date = :date")
    fun observeDay(ownerId: String, date: String): Flow<List<MealWithItems>>

    /** 기간(from~to) 안의 식사들 — Graph 식단 그래프 */
    @Transaction
    @Query("SELECT * FROM meal WHERE owner_id = :ownerId AND date BETWEEN :from AND :to")
    fun observeRange(ownerId: String, from: String, to: String): Flow<List<MealWithItems>>

    /**
     * 기간(from~to) 안에서 식단을 기록한 날짜 ("안 먹음"만 있는 날 포함) — Calendar 탭 표시용.
     * @Transaction: 읽기 한 번이라 동작은 같다. 테스트용 동기 DB 에서 식단 저장(withTransaction) 뒤
     * 트랜잭션이 아닌 Flow 가 갱신 알림을 받지 못하는 문제가 있어 붙였다 (Graph 의 observeRange 와 같은 방식).
     */
    @Transaction
    @Query("SELECT DISTINCT date FROM meal WHERE owner_id = :ownerId AND date BETWEEN :from AND :to ORDER BY date")
    fun observeDatesBetween(ownerId: String, from: String, to: String): Flow<List<String>>

    /**
     * 처음 식단을 기록한 날 (없으면 null) — 그 전 날짜는 권장량으로 채우지 않는다.
     * Flow 가 아니라 한 번 읽기: 식사가 바뀌면 [observeRange] 가 다시 오므로 그때 같이 읽는다.
     */
    @Query("SELECT MIN(date) FROM meal WHERE owner_id = :ownerId")
    suspend fun getFirstDate(ownerId: String): String?

    @Transaction
    @Query("SELECT * FROM meal WHERE owner_id = :ownerId AND date = :date")
    suspend fun getDay(ownerId: String, date: String): List<MealWithItems>

    @Query("SELECT * FROM meal WHERE owner_id = :ownerId AND date = :date AND meal_type = :type")
    suspend fun getMeal(ownerId: String, date: String, type: MealType): MealEntity?

    @Query("SELECT * FROM meal WHERE id = :id")
    suspend fun getMealById(id: Long): MealEntity?

    @Insert
    suspend fun insertMeal(meal: MealEntity): Long

    @Update
    suspend fun updateMeal(meal: MealEntity)

    @Delete
    suspend fun deleteMeal(meal: MealEntity)

    @Query("SELECT * FROM meal_item WHERE meal_id = :mealId ORDER BY id")
    suspend fun getItems(mealId: Long): List<MealItemEntity>

    @Query("SELECT * FROM meal_item WHERE id = :id")
    suspend fun getItem(id: Long): MealItemEntity?

    @Insert
    suspend fun insertItem(item: MealItemEntity): Long

    @Update
    suspend fun updateItem(item: MealItemEntity)

    @Query("DELETE FROM meal_item WHERE id = :id")
    suspend fun deleteItem(id: Long)

    /** 최근에 먹은 음식 (이름별로 가장 최근 1개, 최근 것부터) — 빠른 입력용 */
    @Query(
        """
        SELECT * FROM meal_item WHERE id IN (
            SELECT MAX(i.id) FROM meal_item i JOIN meal m ON m.id = i.meal_id
            WHERE m.owner_id = :ownerId GROUP BY i.name
        )
        ORDER BY id DESC LIMIT :limit
        """
    )
    suspend fun recentItems(ownerId: String, limit: Int): List<MealItemEntity>
}
