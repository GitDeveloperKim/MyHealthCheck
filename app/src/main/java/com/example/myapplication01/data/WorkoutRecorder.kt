package com.example.myapplication01.data

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.util.Log
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.exercise.PersonalBest
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * 운동 완료 기록 저장.
 * 타이머 화면은 [운동 완료] 직후 바로 닫히므로, 화면(Activity)과 상관없이 앱 전체 범위에서 백그라운드로 저장한다.
 * 저장하기 전 그 운동의 지난 기록과 비교해 최고 기록을 넘었으면 토스트로 알려 준다.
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
                val dao = AppDatabase.getInstance(appContext).workoutRecordDao()
                val previous = record.exerciseId?.let { dao.getByExercise(record.ownerId, it) }.orEmpty()
                dao.insert(record)
                PersonalBest.beaten(previous, record)?.let { text ->
                    Handler(Looper.getMainLooper()).post { Toast.makeText(appContext, text, Toast.LENGTH_LONG).show() }
                }
            } catch (e: Exception) {
                Log.e(TAG, "운동 기록 저장 실패", e)
            }
        }
    }
}
