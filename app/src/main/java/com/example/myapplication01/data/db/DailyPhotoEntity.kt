package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * 오늘의 오운완 사진 — 계정당 하루 1장 (README 기획안 6장 `daily_photo` 테이블).
 * (owner_id, date) 가 기본키라 같은 날 다시 저장하면 교체된다.
 */
@Entity(tableName = "daily_photo", primaryKeys = ["owner_id", "date"])
data class DailyPhotoEntity(
    @ColumnInfo(name = "owner_id")
    val ownerId: String,
    /** yyyy-MM-dd */
    val date: String,
    /**
     * 암호화된 사진 파일 경로. 앱 내부 저장소(Context.filesDir) 기준 상대 경로
     * 예) workout_photos/{owner_id}/2026-12-01.jpg.enc
     */
    @ColumnInfo(name = "photo_path")
    val photoPath: String,
    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
