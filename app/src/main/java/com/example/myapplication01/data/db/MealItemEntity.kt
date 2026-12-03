package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

/**
 * 식사 안의 음식 하나 (README 2차 기획 D-4 `meal_item` 테이블, DB 버전 6). 식사를 지우면 함께 지워진다.
 */
@Entity(
    tableName = "meal_item",
    foreignKeys = [
        ForeignKey(
            entity = MealEntity::class,
            parentColumns = ["id"],
            childColumns = ["meal_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("meal_id")],
)
data class MealItemEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "meal_id")
    val mealId: Long,
    /** 음식 목록(assets/foods_kr.json)의 코드. 직접 입력이면 null */
    @ColumnInfo(name = "food_code")
    val foodCode: String? = null,
    val name: String,
    /** 인분 (0.5, 1, 1.5, 2 …). 직접 입력이면 1 */
    val servings: Double = 1.0,
    /** 이 음식의 kcal (인분 × 1인분 kcal, 직접 입력이면 입력값) */
    val kcal: Int,
    val source: FoodSource,
)

/** 식사 + 그 식사의 음식들 (음식은 넣은 순서대로) */
data class MealWithItems(
    @Embedded val meal: MealEntity,
    @Relation(parentColumn = "id", entityColumn = "meal_id")
    val items: List<MealItemEntity>,
) {
    val kcal: Int get() = items.sumOf { it.kcal }
    val sortedItems: List<MealItemEntity> get() = items.sortedBy { it.id }
}
