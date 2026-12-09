package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * 운동 목록의 운동 하나 (README 기획안 6장 `exercise` 테이블).
 * - 기본 운동: [ownerId] = null. 앱 첫 실행 때 [DefaultExercises] 로 채운다.
 * - 사용자가 추가한 운동(예정): [ownerId] = 그 사용자의 owner id.
 */
@Entity(
    tableName = "exercise",
    indices = [Index("owner_id")],
)
data class ExerciseEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    /** null = 기본 운동, 값 = 그 사용자가 추가한 운동 ([com.example.myapplication01.util.OwnerId]) */
    @ColumnInfo(name = "owner_id")
    val ownerId: String? = null,
    val name: String,
    val category: ExerciseCategory,
    val description: String = "",
    /** 기본 운동 그림의 리소스 "이름" (예: ic_muscle_chest_64). R.drawable 숫자는 빌드마다 바뀔 수 있어 이름으로 저장 */
    @ColumnInfo(name = "image_res_name")
    val imageResName: String? = null,
    /** 사용자가 추가한 운동의 그림 파일 경로 (운동 추가 화면 구현 시 사용) */
    @ColumnInfo(name = "custom_image_path")
    val customImagePath: String? = null,
    /** 삭제해도 행은 남기고 숨긴다 (지난 운동 기록과의 연결 유지) */
    @ColumnInfo(name = "is_deleted")
    val isDeleted: Boolean = false,
    /** 주의할 점 (줄마다 하나, 버전 5). 기본 운동은 앱 코드의 설명을 쓰므로 비어 있음 */
    val caution: String? = null,
    /** 사용자가 넣은 운동 영상 링크 (http/https, 버전 5). 없으면 유튜브 검색 링크를 연다 */
    @ColumnInfo(name = "video_url")
    val videoUrl: String? = null,
    /**
     * 운동 강도 MET (버전 7). null 이면 부위 기본값([com.example.myapplication01.data.energy.EnergyCalculator.defaultMet]).
     * 유산소 기본 운동은 운동마다 값이 있고(걷기 3.5 · 달리기 8 …), 내 운동은 추가할 때 비교 표를 보고 넣는다.
     */
    val met: Double? = null,
    @ColumnInfo(name = "created_at")
    val createdAt: Long = System.currentTimeMillis(),
)
