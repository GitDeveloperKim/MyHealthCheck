package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 운동 완료 1번 = 1행 (README 기획안 6장 `workout_record` 테이블).
 * 타이머에서 마지막 세트의 [운동 완료] 를 눌렀을 때만 저장한다.
 *
 * 운동 이름 · 부위는 기록 시점 값을 그대로 저장(스냅샷)해서,
 * 나중에 사용자가 운동을 수정 · 삭제해도 지난 기록은 그대로 남는다.
 */
@Entity(
    tableName = "workout_record",
    foreignKeys = [
        ForeignKey(
            entity = ExerciseEntity::class,
            parentColumns = ["id"],
            childColumns = ["exercise_id"],
            onDelete = ForeignKey.SET_NULL,
        ),
    ],
    indices = [
        Index(value = ["owner_id", "date"]),
        Index(value = ["exercise_id"]),
    ],
)
data class WorkoutRecordEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** 계정 구분 ([com.example.myapplication01.util.OwnerId]) */
    @ColumnInfo(name = "owner_id")
    val ownerId: String,
    /** 연결된 운동. 운동 목록을 거치지 않았거나 운동이 실제로 지워지면 null */
    @ColumnInfo(name = "exercise_id")
    val exerciseId: Long?,
    @ColumnInfo(name = "exercise_name")
    val exerciseName: String,
    val category: ExerciseCategory,
    /** 운동한 날짜 yyyy-MM-dd (첫 세트를 시작한 날, 기기 시간대 기준) */
    val date: String,
    /** 첫 세트 시작 시각 (epoch ms) — 목록 정렬, "시간" 표시 */
    @ColumnInfo(name = "started_at")
    val startedAt: Long,
    /** [운동 완료] 를 누른 시각 (epoch ms) */
    @ColumnInfo(name = "finished_at")
    val finishedAt: Long,
    /** 완료 세트 수 — 그래프의 부위별 "횟수" (유산소는 1) */
    val sets: Int,
    /** 세트당 횟수 (유산소는 0) */
    val reps: Int,
    /** 총 운동 시간 (실제로 운동한 시간) */
    @ColumnInfo(name = "exercise_ms")
    val exerciseMs: Long,
    /** 총 휴식 시간 (실제로 쉰 시간 — 건너뛰기 · 휴식 중 Start 로 일찍 끝내면 그만큼 짧다) */
    @ColumnInfo(name = "rest_ms")
    val restMs: Long,
    /** 들어 올린 무게(kg, 버전 7). null = 맨몸 운동 · 유산소 · 무게를 넣기 전의 기록 → 볼륨에서 빠진다 */
    @ColumnInfo(name = "weight_kg")
    val weightKg: Double? = null,
    /** 기록할 때의 운동 강도 MET (버전 7, 스냅샷). null 이면 부위 기본값 (버전 7 전 기록) */
    val met: Double? = null,
) {
    /** 볼륨(kg) = 세트 × 횟수 × 무게. 무게가 없으면 null */
    val volumeKg: Double? get() = weightKg?.let { sets * reps * it }
}
