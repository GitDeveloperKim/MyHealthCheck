package com.example.myapplication01.data.diet

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import androidx.room.withTransaction
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.db.MealEntity
import com.example.myapplication01.data.db.MealItemEntity
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.photo.MealPhotoStore
import kotlinx.coroutines.withContext

/**
 * 식단 기록 저장 규칙 (README 2차 기획 D-1 · D-2) 을 한 곳에 모은다.
 *
 * - 한 날짜 · 한 식사 종류에 식사(meal)는 하나. 음식을 넣거나 사진을 붙이면 필요할 때 만든다.
 * - 음식을 넣거나 사진을 붙이면 "안 먹음"은 풀린다 (먹었으니까).
 * - "안 먹음"은 음식 · 사진이 없는 끼니에만 할 수 있다.
 * - 음식 · 사진 · 안 먹음이 모두 없어진 식사는 지운다 → 다시 "입력 안 한 끼니" (그래프에서 권장량으로 채움).
 */
class DietRepository(
    private val db: AppDatabase,
    private val photos: MealPhotoStore,
) {
    private val dao get() = db.mealDao()

    /** 음식 하나를 그 끼니에 넣는다. 넣은 음식 id */
    suspend fun addItem(
        ownerId: String,
        date: String,
        type: MealType,
        name: String,
        kcal: Int,
        servings: Double = 1.0,
        foodCode: String? = null,
        source: FoodSource = if (foodCode == null) FoodSource.MANUAL else FoodSource.PRESET,
    ): Long {
        require(name.isNotBlank() && kcal >= 0 && servings > 0) { "잘못된 음식: $name / $kcal / $servings" }
        return db.withTransaction {
            val meal = mealForInput(ownerId, date, type)
            dao.insertItem(
                MealItemEntity(mealId = meal.id, foodCode = foodCode, name = name.trim(), servings = servings, kcal = kcal, source = source)
            )
        }
    }

    /** 목록의 음식을 인분만큼 넣는다 */
    suspend fun addFood(ownerId: String, date: String, type: MealType, food: FoodCatalog.Food, servings: Double): Long =
        addItem(ownerId, date, type, food.name, food.kcalFor(servings), servings, food.code, FoodSource.PRESET)

    /**
     * "안 먹음" 켜기 / 끄기. 켜려는 끼니에 이미 음식이나 사진이 있으면 false (바꾸지 않음).
     */
    suspend fun setSkipped(ownerId: String, date: String, type: MealType, skipped: Boolean): Boolean = db.withTransaction {
        val meal = dao.getMeal(ownerId, date, type)
        if (skipped) {
            when {
                meal == null -> dao.insertMeal(MealEntity(ownerId = ownerId, date = date, mealType = type, skipped = true))
                meal.photoPath != null || dao.getItems(meal.id).isNotEmpty() -> return@withTransaction false
                else -> dao.updateMeal(meal.copy(skipped = true))
            }
        } else if (meal != null) {
            dao.updateMeal(meal.copy(skipped = false))
            deleteIfEmpty(meal.id)
        }
        true
    }

    /** 인분 · kcal · 이름 고치기 */
    suspend fun updateItem(item: MealItemEntity) {
        require(item.name.isNotBlank() && item.kcal >= 0 && item.servings > 0)
        dao.updateItem(item.copy(name = item.name.trim()))
    }

    suspend fun deleteItem(itemId: Long) = db.withTransaction {
        val item = dao.getItem(itemId) ?: return@withTransaction
        dao.deleteItem(itemId)
        deleteIfEmpty(item.mealId)
    }

    /** 갤러리 사진을 그 끼니의 사진으로 (있으면 교체). 저장하지 못하면 false */
    suspend fun savePhoto(resolver: ContentResolver, uri: Uri, ownerId: String, date: String, type: MealType): Boolean {
        val meal = db.withTransaction { mealForInput(ownerId, date, type) }
        val path = withContext(AppDispatchers.io) { photos.saveFromUri(resolver, uri, ownerId, date, meal.id) }
        db.withTransaction {
            val current = dao.getMealById(meal.id) ?: return@withTransaction
            if (path != null) dao.updateMeal(current.copy(photoPath = path)) else deleteIfEmpty(meal.id)
        }
        return path != null
    }

    suspend fun removePhoto(ownerId: String, date: String, type: MealType) {
        val meal = dao.getMeal(ownerId, date, type) ?: return
        val path = meal.photoPath ?: return
        db.withTransaction {
            dao.updateMeal(meal.copy(photoPath = null))
            deleteIfEmpty(meal.id)
        }
        withContext(AppDispatchers.io) { photos.delete(path) }
    }

    /** 다른 날 같은 끼니의 음식을 그대로 넣는다 ("어제 점심과 같게"). 넣은 음식 수 */
    suspend fun copyMeal(ownerId: String, fromDate: String, toDate: String, type: MealType): Int {
        val source = dao.getMeal(ownerId, fromDate, type) ?: return 0
        val items = dao.getItems(source.id)
        if (items.isEmpty()) return 0
        db.withTransaction {
            val target = mealForInput(ownerId, toDate, type)
            items.forEach { dao.insertItem(it.copy(id = 0, mealId = target.id)) }
        }
        return items.size
    }

    /** 최근에 먹은 음식 (이름별 1개, 최근 것부터) */
    suspend fun recentItems(ownerId: String, limit: Int = RECENT_LIMIT): List<MealItemEntity> = dao.recentItems(ownerId, limit)

    /** 입력할 식사: 없으면 만들고, "안 먹음"이었으면 푼다 (트랜잭션 안에서 부른다) */
    private suspend fun mealForInput(ownerId: String, date: String, type: MealType): MealEntity {
        val existing = dao.getMeal(ownerId, date, type)
        return when {
            existing == null -> {
                val created = MealEntity(ownerId = ownerId, date = date, mealType = type)
                created.copy(id = dao.insertMeal(created))
            }
            existing.skipped -> existing.copy(skipped = false).also { dao.updateMeal(it) }
            else -> existing
        }
    }

    private suspend fun deleteIfEmpty(mealId: Long) {
        val meal = dao.getMealById(mealId) ?: return
        if (!meal.skipped && meal.photoPath == null && meal.memo == null && dao.getItems(mealId).isEmpty()) dao.deleteMeal(meal)
    }

    companion object {
        const val RECENT_LIMIT = 10

        fun of(context: Context) = DietRepository(AppDatabase.getInstance(context), MealPhotoStore.get(context))
    }
}
