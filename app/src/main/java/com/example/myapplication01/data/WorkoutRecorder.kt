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
                insert(appContext, record)
            } catch (e: Exception) {
                Log.e(TAG, "운동 기록 저장 실패", e)
            }
        }
    }

    /**
     * 지운 기록 되살리기 (기록 보기의 [되돌리기]). 같은 id · 내용으로 다시 넣어 그래프 · 달력도 그대로 돌아온다.
     * 그 사이 운동이 DB 에서 아예 없어졌으면 운동 연결만 빼고 넣는다 (이름 · 부위는 기록에 남아 있음).
     */
    suspend fun restore(context: Context, record: WorkoutRecordEntity) {
        val dao = AppDatabase.getInstance(context.applicationContext).workoutRecordDao()
        try {
            dao.insert(record)
        } catch (e: android.database.sqlite.SQLiteConstraintException) {
            dao.insert(record.copy(exerciseId = null))
        }
    }

    /**
     * 바로 저장하고 끝날 때까지 기다린다 (홈 화면 위젯 — 리시버가 끝나기 전에 저장을 마쳐야 한다).
     * 최고 기록을 넘었으면 토스트. @return 최고 기록 문구 (넘지 않았으면 null)
     */
    suspend fun insert(context: Context, record: WorkoutRecordEntity): String? {
        val appContext = context.applicationContext
        val dao = AppDatabase.getInstance(appContext).workoutRecordDao()
        val previous = record.exerciseId?.let { dao.getByExercise(record.ownerId, it) }.orEmpty()
        dao.insert(record)
        return PersonalBest.beaten(appContext, previous, record)?.also { text ->
            Handler(Looper.getMainLooper()).post { Toast.makeText(appContext, text, Toast.LENGTH_LONG).show() }
        }
    }
}
