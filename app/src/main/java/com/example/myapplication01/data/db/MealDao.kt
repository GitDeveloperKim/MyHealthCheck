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
