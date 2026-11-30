package com.example.myapplication01.vo

data class HealthItem(
    var healthImage: Int,
    var healthName: String,
    var healthDescription: String,
    /** 수행할 세트 수 (목록에서 사용자가 수정) */
    var sets: Int = 3,
    /** 세트당 횟수 (목록에서 사용자가 수정) */
    var reps: Int = 10
)
