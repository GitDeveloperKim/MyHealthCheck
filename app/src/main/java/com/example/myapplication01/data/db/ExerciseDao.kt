package com.example.myapplication01.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface ExerciseDao {

    /**
     * 운동 목록 화면에 보여줄 운동: 기본 운동 + 이 사용자가 추가한 운동 (삭제된 것 제외), 등록 순서대로.
     * DB 가 바뀌면(운동 추가/삭제) 새 목록을 다시 내보낸다.
     */
    @Query(
        """
        SELECT * FROM exercise
        WHERE is_deleted = 0 AND (owner_id IS NULL OR owner_id = :ownerId)
        ORDER BY id
        """
    )
    fun observeVisible(ownerId: String?): Flow<List<ExerciseEntity>>

    /** [observeVisible] 과 같은 목록을 한 번만 읽는다 (홈 화면 위젯) */
    @Query(
        """
        SELECT * FROM exercise
        WHERE is_deleted = 0 AND (owner_id IS NULL OR owner_id = :ownerId)
        ORDER BY id
        """
    )
    suspend fun getVisible(ownerId: String?): List<ExerciseEntity>

    @Query("SELECT * FROM exercise WHERE id = :id")
    suspend fun getById(id: Long): ExerciseEntity?

    @Insert
    suspend fun insert(exercise: ExerciseEntity): Long

    @Update
    suspend fun update(exercise: ExerciseEntity)

    /** 운동 영상 링크 바꾸기 (null = 지우고 검색 링크 사용) */
    @Query("UPDATE exercise SET video_url = :url WHERE id = :id")
    suspend fun setVideoUrl(id: Long, url: String?)

    @Query("UPDATE exercise SET is_deleted = 1 WHERE id = :id")
    suspend fun markDeleted(id: Long)

    @Query("SELECT COUNT(*) FROM exercise WHERE owner_id IS NULL")
    suspend fun countDefaults(): Int
}
