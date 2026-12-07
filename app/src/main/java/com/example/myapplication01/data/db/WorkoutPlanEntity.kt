package com.example.myapplication01.data.db

import com.example.myapplication01.ui.exercise.WorkoutInputs
import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 앞으로 할 운동 계획 1개 = 1행 (DB 버전 9). 달력에서 오늘 이후 날짜를 눌러 짠다.
 * 운동 이름 · 부위는 계획할 때 그대로 남긴다 (나중에 운동을 지워도 계획은 읽을 수 있게).
 */
@Entity(
    tableName = "workout_plan",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [Index(value = ["owner_id", "date"]), Index(value = ["exercise_id"])],
)
data class WorkoutPlanEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,

    @ColumnInfo(name = "owner_id")
    val ownerId: String,

    /** yyyy-MM-dd */
    val date: String,

    @ColumnInfo(name = "exercise_id")
    val exerciseId: Long?,

    @ColumnInfo(name = "exercise_name")
    val exerciseName: String,

    val category: ExerciseCategory,

    /** 근력: 세트 · 횟수. 유산소는 1 · 0 */
    val sets: Int,
    val reps: Int,

    /** 유산소: 분. 근력은 null */
    val minutes: Int? = null,

    @ColumnInfo(name = "created_at")
    val createdAt: Long,
) {
    val isCardio: Boolean get() = category == ExerciseCategory.CARDIO

    /** "3세트 × 10회" / "30분" (기기 언어) */
    fun amountText(context: Context): String =
        if (isCardio) WorkoutInputs.minutes(context, minutes ?: 0) else WorkoutInputs.setsReps(context, sets, reps)
}
