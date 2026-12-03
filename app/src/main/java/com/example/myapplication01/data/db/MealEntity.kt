package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 식사 한 번 (README 2차 기획 D-4 `meal` 테이블, DB 버전 6).
 * 한 사람 · 한 날짜 · 한 식사 종류에 하나만 있다 (점심에 음식을 더 넣으면 같은 식사에 붙는다).
 *
 * - 음식이 하나 이상 있거나 사진만 있으면 "입력한 끼니".
 * - [skipped] = "안 먹음": 음식 없이 0 kcal. 그래프에서 권장량으로 채우지 않는다.
 * - 음식 · 사진을 모두 지우면 행도 지운다 → 다시 "입력 안 한 끼니"가 된다.
 */
@Entity(
    tableName = "meal",
    indices = [Index(value = ["owner_id", "date", "meal_type"], unique = true)],
)
data class MealEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "owner_id")
    val ownerId: String,
    /** yyyy-MM-dd */
    val date: String,
    @ColumnInfo(name = "meal_type")
    val mealType: MealType,
    /** 암호화된 사진 파일 (filesDir 기준 상대 경로, [com.example.myapplication01.data.photo.MealPhotoStore]) */
    @ColumnInfo(name = "photo_path")
    val photoPath: String? = null,
    /** true = 안 먹음 */
    val skipped: Boolean = false,
    val memo: String? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
)
