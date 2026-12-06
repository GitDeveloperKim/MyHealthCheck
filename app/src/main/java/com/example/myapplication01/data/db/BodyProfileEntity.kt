package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey
import com.example.myapplication01.vo.Sex

/**
 * 계정별 신체 정보 (DB 버전 8). 예전에는 SharedPreferences 에 평문으로 있었다 → 암호화된 DB 로 옮김.
 * 계정당 한 줄 (owner_id = 이메일의 SHA-256).
 */
@Entity(tableName = "body_profile")
data class BodyProfileEntity(
    @PrimaryKey
    @ColumnInfo(name = "owner_id")
    val ownerId: String,

    val age: Int,

    @ColumnInfo(name = "height_cm")
    val heightCm: Float,

    @ColumnInfo(name = "weight_kg")
    val weightKg: Float,

    val sex: Sex,

    @ColumnInfo(name = "updated_at")
    val updatedAt: Long,
)
