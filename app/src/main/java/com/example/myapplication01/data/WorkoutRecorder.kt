package com.example.myapplication01.data

import android.content.Context
import android.util.Log
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.WorkoutRecordEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 운동 완료 기록 저장.
 * 타이머 화면은 [운동 완료] 직후 바로 닫히므로, 화면(Activity)과 상관없이 앱 전체 범위에서 백그라운드로 저장한다.
 */
object WorkoutRecorder {

    private const val TAG = "WorkoutRecorder"

    /** 저장을 실행할 범위. 테스트에서는 바로 실행되는 범위로 바꿔 끼운다 */
    @VisibleForTesting
    var scope: CoroutineScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    fun save(context: Context, record: WorkoutRecordEntity) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                AppDatabase.getInstance(appContext).workoutRecordDao().insert(record)
            } catch (e: Exception) {
                Log.e(TAG, "운동 기록 저장 실패", e)
            }
        }
    }
}
