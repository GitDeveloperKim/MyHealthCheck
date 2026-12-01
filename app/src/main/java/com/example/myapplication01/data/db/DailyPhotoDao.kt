package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface DailyPhotoDao {

    /** 하루 1장: 같은 날 다시 저장하면 교체 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(photo: DailyPhotoEntity)

    @Query("SELECT * FROM daily_photo WHERE owner_id = :ownerId AND date = :date")
    fun observe(ownerId: String, date: String): Flow<DailyPhotoEntity?>

    @Query("SELECT * FROM daily_photo WHERE owner_id = :ownerId AND date = :date")
    suspend fun get(ownerId: String, date: String): DailyPhotoEntity?
}
