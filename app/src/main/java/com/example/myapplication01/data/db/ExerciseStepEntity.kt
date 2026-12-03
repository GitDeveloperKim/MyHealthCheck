package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 운동 방법 한 단계 (README 2차 기획 C-5 `exercise_step` 테이블, DB 버전 5).
 * 사용자가 직접 추가한 운동에 사진 최대 3장 + 사진마다 설명을 넣는다.
 * 기본 운동의 방법은 앱 코드([com.example.myapplication01.ui.exercise.DefaultExerciseGuides])에 들어 있어 이 테이블을 쓰지 않는다.
 */
@Entity(
    tableName = "exercise_step",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index(value = ["exercise_id", "step_no"], unique = true)],
)
data class ExerciseStepEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    @ColumnInfo(name = "exercise_id")
    val exerciseId: Long,
    /** 1 ~ 3 */
    @ColumnInfo(name = "step_no")
    val stepNo: Int,
    /** 암호화된 사진 파일 (filesDir 기준 상대 경로). 사진 없이 설명만 있어도 된다 */
    @ColumnInfo(name = "photo_path")
    val photoPath: String? = null,
    val description: String,
)
