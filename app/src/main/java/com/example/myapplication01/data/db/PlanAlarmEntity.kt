package com.example.myapplication01.data.db

import androidx.room.ColumnInfo
import androidx.room.Entity

/**
 * 계획한 날의 알림 시각 (DB 버전 9). 행이 있으면 알림 켜짐, 없으면 꺼짐.
 * 계정 · 날짜마다 하나.
 */
@Entity(tableName = "plan_alarm", primaryKeys = ["owner_id", "date"])
data class PlanAlarmEntity(
    @ColumnInfo(name = "owner_id")
    val ownerId: String,

    /** yyyy-MM-dd */
    val date: String,

    val hour: Int,
    val minute: Int,
)
