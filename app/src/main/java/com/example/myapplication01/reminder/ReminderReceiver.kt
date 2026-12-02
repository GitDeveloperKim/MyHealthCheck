package com.example.myapplication01.reminder

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.AppDispatchers
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * - 매일 알림 시각: 다음 날 같은 시각으로 다시 예약하고, 운동을 쉰 날 수를 확인해 알림을 띄운다.
 * - 재부팅 · 앱 업데이트: 알람이 지워지므로 설정대로 다시 예약한다.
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
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> WorkoutReminder.sync(appContext)
        }
    }

    companion object {
        private const val TAG = "ReminderReceiver"

        /** 확인을 실행할 범위. 테스트에서는 바로 실행되는 범위로 바꿔 끼운다 */
        @VisibleForTesting
        var scope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)
    }
}
