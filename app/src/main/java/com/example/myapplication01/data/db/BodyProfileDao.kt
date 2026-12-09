package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query

@Dao
interface BodyProfileDao {

    @Query("SELECT * FROM body_profile WHERE owner_id = :ownerId")
    suspend fun get(ownerId: String): BodyProfileEntity?

    /** 같은 계정이면 덮어쓴다 */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun save(profile: BodyProfileEntity)
}
