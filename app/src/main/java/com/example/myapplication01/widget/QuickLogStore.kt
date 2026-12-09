package com.example.myapplication01.widget

import android.content.Context
import android.content.SharedPreferences
import com.example.myapplication01.data.db.ExerciseCategory

/**
 * 위젯마다 [QuickLogState] 저장 (SharedPreferences, 키 앞에 위젯 id).
 * 운동 이름 · 세트 수 정도라 암호화 DB 에 넣지 않는다. 기록 자체는 DB(workout_record)에 저장한다.
 * 리시버 안(백그라운드)에서 쓰므로 바로 디스크에 쓴다(commit) — 리시버가 끝난 뒤 프로세스가 죽어도 남게.
 */
object QuickLogStore {

    private const val PREFS_NAME = "quick_log_widget"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private fun key(widgetId: Int, name: String) = "w${widgetId}_$name"

    fun load(context: Context, widgetId: Int): QuickLogState {
        val p = prefs(context)
        fun k(name: String) = key(widgetId, name)
        if (!p.contains(k("sets"))) return QuickLogState()
        return QuickLogState(
            ownerId = p.getString(k("owner"), null),
            exerciseId = if (p.contains(k("exercise_id"))) p.getLong(k("exercise_id"), 0L) else null,
            exerciseName = p.getString(k("exercise_name"), "").orEmpty(),
            category = p.getString(k("category"), null)?.let { runCatching { ExerciseCategory.valueOf(it) }.getOrNull() },
            met = p.getString(k("met"), null)?.toDoubleOrNull(),
            sets = p.getInt(k("sets"), QuickLogState.DEFAULT_SETS),
            reps = p.getInt(k("reps"), QuickLogState.DEFAULT_REPS),
            weightKg = p.getString(k("weight"), null)?.toDoubleOrNull(),
            minutes = p.getInt(k("minutes"), QuickLogState().minutes),
            phase = p.getString(k("phase"), null)?.let { runCatching { QuickLogState.Phase.valueOf(it) }.getOrNull() }
                ?: QuickLogState.Phase.IDLE,
            doneSets = p.getInt(k("done_sets"), 0),
            exerciseMs = p.getLong(k("exercise_ms"), 0L),
            restMs = p.getLong(k("rest_ms"), 0L),
            startedAt = p.getLong(k("started_at"), 0L),
            phaseStartedAt = p.getLong(k("phase_started_at"), 0L),
            restTargetMs = p.getLong(k("rest_target_ms"), 0L),
            savedSummary = p.getString(k("saved"), null),
        )
    }

    fun save(context: Context, widgetId: Int, s: QuickLogState) {
        fun k(name: String) = key(widgetId, name)
        prefs(context).edit().apply {
            putString(k("owner"), s.ownerId)
            if (s.exerciseId != null) putLong(k("exercise_id"), s.exerciseId) else remove(k("exercise_id"))
            putString(k("exercise_name"), s.exerciseName)
            putString(k("category"), s.category?.name)
            putString(k("met"), s.met?.toString())
            putInt(k("sets"), s.sets)
            putInt(k("reps"), s.reps)
            putString(k("weight"), s.weightKg?.toString())
            putInt(k("minutes"), s.minutes)
            putString(k("phase"), s.phase.name)
            putInt(k("done_sets"), s.doneSets)
            putLong(k("exercise_ms"), s.exerciseMs)
            putLong(k("rest_ms"), s.restMs)
            putLong(k("started_at"), s.startedAt)
            putLong(k("phase_started_at"), s.phaseStartedAt)
            putLong(k("rest_target_ms"), s.restTargetMs)
            putString(k("saved"), s.savedSummary)
        }.commit()
    }

    /** 위젯을 홈 화면에서 지웠을 때 */
    fun delete(context: Context, widgetId: Int) {
        val p = prefs(context)
        val prefix = "w${widgetId}_"
        p.edit().apply { p.all.keys.filter { it.startsWith(prefix) }.forEach(::remove) }.commit()
    }
}
