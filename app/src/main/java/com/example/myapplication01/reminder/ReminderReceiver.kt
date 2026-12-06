package com.example.myapplication01.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.MealType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * - 매일 알림 시각: 다음 날 같은 시각으로 다시 예약하고, 운동을 쉰 날 수를 확인해 알림을 띄운다.
 * - 식사 알림 시각: 그 끼니를 다음 날 같은 시각으로 다시 예약하고, 오늘 그 끼니가 비어 있으면 알림을 띄운다.
 * - 운동 계획 알림 시각: 그날 계획을 알림으로 띄우고 다음 계획 알림을 건다.
 * - 재부팅 · 앱 업데이트: 알람이 지워지므로 설정대로 다시 예약한다 (운동 · 식사 · 계획 모두).
 */
class ReminderReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val appContext = context.applicationContext
        when (intent.action) {
            WorkoutReminder.ACTION_CHECK -> {
                WorkoutReminder.sync(appContext) // 다음 날 예약
                val pending = goAsync()
                scope.launch {
                    try {
                        WorkoutReminder.check(appContext)
                    } catch (e: Exception) {
                        Log.e(TAG, "운동 알림 확인 실패", e)
                    } finally {
                        pending?.finish()
                    }
                }
            }
            MealReminder.ACTION_CHECK -> {
                MealReminder.sync(appContext) // 다음 날 예약
                val type = intent.getStringExtra(MealReminder.EXTRA_MEAL_TYPE)
                    ?.let { runCatching { MealType.valueOf(it) }.getOrNull() } ?: return
                val pending = goAsync()
                scope.launch {
                    try {
                        MealReminder.check(appContext, type)
                    } catch (e: Exception) {
                        Log.e(TAG, "식사 알림 확인 실패", e)
                    } finally {
                        pending?.finish()
                    }
                }
            }
            PlanReminder.ACTION_FIRE -> {
                val date = intent.getStringExtra(PlanReminder.EXTRA_DATE)
                val pending = goAsync()
                scope.launch {
                    try {
                        PlanReminder.fire(appContext, date)
                    } catch (e: Exception) {
                        Log.e(TAG, "운동 계획 알림 실패", e)
                    } finally {
                        pending?.finish()
                    }
                }
            }
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                WorkoutReminder.sync(appContext)
                MealReminder.sync(appContext)
                PlanReminder.syncLater(appContext)
            }
        }
    }

    companion object {
        private const val TAG = "ReminderReceiver"

        /** 확인을 실행할 범위. 테스트에서는 바로 실행되는 범위로 바꿔 끼운다 */
        @VisibleForTesting
        var scope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    }
}
