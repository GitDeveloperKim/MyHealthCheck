package com.example.myapplication01.vo

import com.example.myapplication01.data.db.ExerciseCategory

data class HealthItem(
    var healthImage: Int,
    var healthName: String,
    var healthDescription: String,
    /** 수행할 세트 수 (목록에서 사용자가 수정) */
    var sets: Int = 3,
    /** 세트당 횟수 (목록에서 사용자가 수정) */
    var reps: Int = 10,
    /** DB(exercise 테이블)의 운동 id. 운동 기록 저장 시 연결에 사용 */
    val exerciseId: Long? = null,
    /** 운동 부위 */
    val category: ExerciseCategory? = null,
    /** 사용자가 직접 추가한 운동이면 true ("내 운동" 표시, 길게 눌러 삭제 가능) */
    val isCustom: Boolean = false,
)
