package com.example.myapplication01.widget

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.WorkoutRecorder
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.ui.activity.TimerActivity
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.roundToInt

/**
 * 홈 화면 위젯 (4×2): 빠른 운동 기록 + 타이머.
 *
 * - 운동 고르기: ◀ ▶ 로 운동 목록을 넘기거나, 이름을 누르면 목록 창([QuickLogPickerActivity]).
 *   고르면 그 운동의 마지막 기록(세트 · 횟수 · 무게, 유산소는 분)으로 채운다. 기록이 없으면 3세트 × 10회 · 맨몸.
 * - 세트 · 횟수 · 무게(2.5kg 단위, 값을 누르면 직접 입력)는 [−] [+]. 유산소는 분(5분 단위).
 * - [입력하기] 를 바로 누르면 정한 값과 **추정 시간**(세트당 1분 + 세트 사이 휴식)으로 기록한다.
 * - [⏱ 시작] 으로 타이머를 쓰면 **실제 시간**으로 기록한다:
 *   세트 운동(시간이 올라감) → [세트 끝] → 휴식(앱 타이머 기본 휴식 시간, 남은 시간이 줄어듦, 끝나면 진동 · 알림)
 *   → [다음 세트] … 마지막 세트의 [세트 끝] 이면 "모든 세트 끝" — 횟수 · 무게를 고친 뒤 [입력하기] 로 저장.
 *   저장은 언제나 [입력하기] 하나. 도중에 누르면 그때까지 한 세트로 저장, ✕ 는 취소.
 * - 로그아웃 상태면 "앱에서 로그인해 주세요" (누르면 앱).
 *
 * 위젯 글자는 1초마다 바꿀 수 없어서, 흐르는 시간은 위젯 안 Chronometer 가 스스로 센다.
 */
class QuickLogWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        val appContext = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                appWidgetIds.forEach { refresh(appContext, it) }
            } catch (e: Exception) {
                Log.e(TAG, "위젯 갱신 실패", e)
            } finally {
                pending?.finish()
            }
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        appWidgetIds.forEach {
            cancelRestAlarm(context, it)
            QuickLogStore.delete(context, it)
        }
    }

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action
        if (action == null || !action.startsWith(ACTION_PREFIX)) {
            super.onReceive(context, intent)
            return
        }
        val widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) return
        val appContext = context.applicationContext
        val pending = goAsync()
        scope.launch {
            try {
                handle(appContext, widgetId, action, intent.getLongExtra(EXTRA_PHASE_STARTED_AT, 0L))
            } catch (e: Exception) {
                Log.e(TAG, "위젯 동작 실패: $action", e)
            } finally {
                pending?.finish()
            }
        }
    }

    companion object {
        private const val TAG = "QuickLogWidget"

        private const val ACTION_PREFIX = "com.example.myapplication01.widget.QUICK_LOG_"
        const val ACTION_PREV = ACTION_PREFIX + "PREV"
        const val ACTION_NEXT = ACTION_PREFIX + "NEXT"
        const val ACTION_SETS_MINUS = ACTION_PREFIX + "SETS_MINUS"
        const val ACTION_SETS_PLUS = ACTION_PREFIX + "SETS_PLUS"
        const val ACTION_REPS_MINUS = ACTION_PREFIX + "REPS_MINUS"
        const val ACTION_REPS_PLUS = ACTION_PREFIX + "REPS_PLUS"
        const val ACTION_WEIGHT_MINUS = ACTION_PREFIX + "WEIGHT_MINUS"
        const val ACTION_WEIGHT_PLUS = ACTION_PREFIX + "WEIGHT_PLUS"
        const val ACTION_MINUTES_MINUS = ACTION_PREFIX + "MINUTES_MINUS"
        const val ACTION_MINUTES_PLUS = ACTION_PREFIX + "MINUTES_PLUS"
        /** [⏱ 시작] · [세트 끝] · [다음 세트] — 지금 단계에 따라 */
        const val ACTION_TIMER = ACTION_PREFIX + "TIMER"
        const val ACTION_CANCEL = ACTION_PREFIX + "CANCEL"
        const val ACTION_SAVE = ACTION_PREFIX + "SAVE"
        /** 휴식 시간이 다 됨 (알람) */
        const val ACTION_REST_DONE = ACTION_PREFIX + "REST_DONE"

        private const val EXTRA_PHASE_STARTED_AT = "phase_started_at"

        /** 버튼마다 PendingIntent 가 겹치지 않게: requestCode = 위젯 id × 이 값 + 버튼 번호 */
        private const val REQUEST_STRIDE = 32
        private val BUTTON_ACTIONS = listOf(
            R.id.widget_prev to ACTION_PREV,
            R.id.widget_next to ACTION_NEXT,
            R.id.widget_sets_minus to ACTION_SETS_MINUS,
            R.id.widget_sets_plus to ACTION_SETS_PLUS,
            R.id.widget_reps_minus to ACTION_REPS_MINUS,
            R.id.widget_reps_plus to ACTION_REPS_PLUS,
            R.id.widget_weight_minus to ACTION_WEIGHT_MINUS,
            R.id.widget_weight_plus to ACTION_WEIGHT_PLUS,
            R.id.widget_minutes_minus to ACTION_MINUTES_MINUS,
            R.id.widget_minutes_plus to ACTION_MINUTES_PLUS,
            R.id.widget_timer_button to ACTION_TIMER,
            R.id.widget_cancel to ACTION_CANCEL,
            R.id.widget_save to ACTION_SAVE,
        )
        private const val REQUEST_REST_ALARM = 20
        private const val REQUEST_PICK_EXERCISE = 21
        private const val REQUEST_PICK_WEIGHT = 22
        private const val REQUEST_OPEN_APP = 23

        const val REST_CHANNEL_ID = "quick_log_rest"
        const val REST_NOTIFICATION_ID = 1004

        /** 세트 사이 휴식 = 앱 타이머의 기본 휴식 시간 */
        val restMs: Long get() = TimerActivity.DEFAULT_REST_MS

        /** 위젯 작업을 실행할 범위. 테스트에서는 바로 실행되는 범위로 바꿔 끼운다 */
        @VisibleForTesting
        var scope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)

        /** 버튼을 빨리 여러 번 눌러도 하나씩 (읽기 → 바꾸기 → 쓰기가 섞이지 않게) */
        private val lock = Mutex()

        // ---------- 바깥에서 부르는 것 ----------

        /** 로그인 · 로그아웃 · 운동 추가 / 삭제 뒤 모든 위젯을 다시 그린다 (기다리지 않음) */
        fun refreshAll(context: Context) {
            val appContext = context.applicationContext
            val ids = widgetIds(appContext)
            if (ids.isEmpty()) return
            scope.launch {
                try {
                    ids.forEach { refresh(appContext, it) }
                } catch (e: Exception) {
                    Log.e(TAG, "위젯 갱신 실패", e)
                }
            }
        }

        fun widgetIds(context: Context): IntArray =
            AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, QuickLogWidget::class.java))

        /** 지금 상태 확인(계정 · 운동이 그대로인지, 휴식이 끝났는지) 후 다시 그리기 */
        suspend fun refresh(context: Context, widgetId: Int) = lock.withLock {
            val state = checked(context, widgetId, QuickLogStore.load(context, widgetId))
            commit(context, widgetId, state)
        }

        /** 목록 창에서 운동을 골랐을 때 */
        suspend fun selectExercise(context: Context, widgetId: Int, exerciseId: Long) = lock.withLock {
            val state = checked(context, widgetId, QuickLogStore.load(context, widgetId))
            val owner = state.ownerId
            val exercise = AppDatabase.getInstance(context).exerciseDao().getById(exerciseId)
            val next = if (owner == null || exercise == null || state.inSession) state else select(context, owner, state, exercise)
            commit(context, widgetId, next)
        }

        /** 무게를 직접 넣었을 때 (null = 맨몸) */
        suspend fun setWeight(context: Context, widgetId: Int, kg: Double?) = lock.withLock {
            commit(context, widgetId, QuickLogStore.load(context, widgetId).withWeight(kg))
        }

        /** 위젯에서 지금 운동을 바꿀 수 있는지 (타이머 중에는 안 됨) — 목록 창에서 확인 */
        fun canChooseExercise(context: Context, widgetId: Int): Boolean =
            OwnerId.current(context) != null && !QuickLogStore.load(context, widgetId).inSession

        fun currentState(context: Context, widgetId: Int): QuickLogState = QuickLogStore.load(context, widgetId)

        // ---------- 버튼 ----------

        @VisibleForTesting
        suspend fun handle(context: Context, widgetId: Int, action: String, alarmPhaseStartedAt: Long = 0L) = lock.withLock {
            val saved = QuickLogStore.load(context, widgetId)
            // 휴식을 일찍 끝냈거나 취소한 뒤 늦게 울린 알람은 무시 (확인 전에 본다 — 확인하면 이미 대기로 바뀌어 있다)
            val restAlarm = action == ACTION_REST_DONE &&
                saved.phase == QuickLogState.Phase.RESTING && saved.phaseStartedAt == alarmPhaseStartedAt
            var state = checked(context, widgetId, saved)
            val owner = state.ownerId
            if (owner == null) {
                commit(context, widgetId, state)
                return@withLock
            }
            val now = AppClock.now()
            state = when (action) {
                ACTION_PREV, ACTION_NEXT -> if (state.inSession) state else step(context, owner, state, if (action == ACTION_NEXT) 1 else -1)
                ACTION_SETS_MINUS -> state.changeSets(-1)
                ACTION_SETS_PLUS -> state.changeSets(1)
                ACTION_REPS_MINUS -> state.changeReps(-1)
                ACTION_REPS_PLUS -> state.changeReps(1)
                ACTION_WEIGHT_MINUS -> state.changeWeight(-1)
                ACTION_WEIGHT_PLUS -> state.changeWeight(1)
                ACTION_MINUTES_MINUS -> state.changeMinutes(-1)
                ACTION_MINUTES_PLUS -> state.changeMinutes(1)
                ACTION_TIMER -> {
                    clearRestNotification(context)
                    if (state.phase == QuickLogState.Phase.EXERCISING) state.endSet(now, restMs) else state.startSet(now)
                }
                ACTION_CANCEL -> {
                    clearRestNotification(context)
                    state.cancelSession()
                }
                ACTION_SAVE -> {
                    clearRestNotification(context)
                    save(context, owner, state, now)
                }
                ACTION_REST_DONE -> {
                    if (restAlarm && state.ownerId == saved.ownerId) {
                        val ready = state.restDone(minOf(now, state.restEndsAt))
                        alertRestDone(context, ready)
                        ready
                    } else state
                }
                else -> state
            }
            commit(context, widgetId, state)
        }

        /** 상태 저장 + 휴식 알람 맞추기 + 다시 그리기 */
        private fun commit(context: Context, widgetId: Int, state: QuickLogState) {
            QuickLogStore.save(context, widgetId, state)
            if (state.phase == QuickLogState.Phase.RESTING) scheduleRestAlarm(context, widgetId, state) else cancelRestAlarm(context, widgetId)
            AppWidgetManager.getInstance(context).updateAppWidget(widgetId, render(context, widgetId, state))
        }

        // ---------- 계정 · 운동 확인 ----------

        /**
         * - 로그아웃: 타이머 취소 (ownerId = null → "로그인해 주세요")
         * - 다른 계정: 처음부터
         * - 고른 운동이 지워졌거나 아직 없으면: 목록의 첫 운동
         * - 휴식 시간이 이미 지났으면(알람이 늦거나 재부팅): 다음 세트 대기로
         */
        private suspend fun checked(context: Context, widgetId: Int, saved: QuickLogState): QuickLogState {
            val owner = OwnerId.current(context) ?: return saved.cancelSession().copy(ownerId = null)
            var state = if (saved.ownerId == owner) saved else QuickLogState(ownerId = owner)
            val visible = AppDatabase.getInstance(context).exerciseDao().getVisible(owner)
            val current = visible.firstOrNull { it.id == state.exerciseId }
            state = when {
                current != null -> state.copy(exerciseName = current.name, category = current.category, met = current.met)
                visible.isEmpty() -> state.cancelSession().copy(exerciseId = null, exerciseName = "", category = null, met = null)
                else -> select(context, owner, state, visible.first())
            }
            if (state.phase == QuickLogState.Phase.RESTING && AppClock.now() >= state.restEndsAt) {
                state = state.restDone(state.restEndsAt)
            }
            return state
        }

        /** ◀ ▶: 목록에서 앞 / 뒤 운동 (끝에서 처음으로 돌아감) */
        private suspend fun step(context: Context, owner: String, state: QuickLogState, delta: Int): QuickLogState {
            val visible = AppDatabase.getInstance(context).exerciseDao().getVisible(owner)
            if (visible.isEmpty()) return state
            val index = visible.indexOfFirst { it.id == state.exerciseId }.coerceAtLeast(0)
            return select(context, owner, state, visible[Math.floorMod(index + delta, visible.size)])
        }

        /** 운동을 고르면 그 운동의 마지막 기록으로 값을 채운다 */
        private suspend fun select(context: Context, owner: String, state: QuickLogState, exercise: ExerciseEntity): QuickLogState {
            val last = AppDatabase.getInstance(context).workoutRecordDao().getByExercise(owner, exercise.id).firstOrNull()
            val cardio = exercise.category == ExerciseCategory.CARDIO
            return state.cancelSession().copy(
                exerciseId = exercise.id,
                exerciseName = exercise.name,
                category = exercise.category,
                met = exercise.met,
                sets = if (last != null && !cardio) last.sets.coerceIn(QuickLogState.MIN_SETS, QuickLogState.MAX_SETS) else QuickLogState.DEFAULT_SETS,
                reps = if (last != null && !cardio) last.reps.coerceIn(QuickLogState.MIN_REPS, QuickLogState.MAX_REPS) else QuickLogState.DEFAULT_REPS,
                weightKg = if (cardio) null else last?.weightKg,
                minutes = if (last != null && cardio) (last.exerciseMs / 60_000.0).roundToInt().coerceIn(WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES)
                else WorkoutInputs.DEFAULT_CARDIO_MINUTES,
            )
        }

        // ---------- 저장 ----------

        private suspend fun save(context: Context, owner: String, state: QuickLogState, now: Long): QuickLogState {
            val record = state.toRecord(owner, now, restMs) ?: return state
            return try {
                WorkoutRecorder.insert(context, record)
                state.afterSave(summary(context, record))
            } catch (e: Exception) {
                Log.e(TAG, "위젯 운동 기록 저장 실패", e)
                toast(context, context.getString(R.string.widget_save_failed))
                state
            }
        }

        /** "벤치프레스 3세트 × 10회 · 60kg" / "달리기 30분" */
        private fun summary(context: Context, record: WorkoutRecordEntity): String {
            val amount = when {
                record.category == ExerciseCategory.CARDIO ->
                    context.getString(R.string.widget_summary_cardio, (record.exerciseMs / 60_000.0).roundToInt().coerceAtLeast(1))
                record.weightKg != null ->
                    context.getString(R.string.widget_summary_weight, record.sets, record.reps, WorkoutInputs.formatKg(record.weightKg))
                else -> context.getString(R.string.widget_summary_strength, record.sets, record.reps)
            }
            return "${DefaultExerciseGuides.displayName(context, record.exerciseName)} $amount"
        }

        // ---------- 그리기 ----------

        @VisibleForTesting
        fun render(context: Context, widgetId: Int, state: QuickLogState): RemoteViews {
            val views = RemoteViews(context.packageName, R.layout.widget_quick_log)
            if (state.ownerId == null) {
                views.setViewVisibility(R.id.widget_content, View.GONE)
                views.setViewVisibility(R.id.widget_login_message, View.VISIBLE)
                views.setOnClickPendingIntent(R.id.widget_root, openAppIntent(context, widgetId))
                return views
            }
            views.setViewVisibility(R.id.widget_content, View.VISIBLE)
            views.setViewVisibility(R.id.widget_login_message, View.GONE)
            BUTTON_ACTIONS.forEachIndexed { index, (viewId, action) ->
                views.setOnClickPendingIntent(viewId, broadcastIntent(context, widgetId, action, index))
            }
            views.setOnClickPendingIntent(R.id.widget_exercise_name, pickerIntent(context, widgetId, QuickLogPickerActivity.MODE_EXERCISE, REQUEST_PICK_EXERCISE))
            views.setOnClickPendingIntent(R.id.widget_weight_value, pickerIntent(context, widgetId, QuickLogPickerActivity.MODE_WEIGHT, REQUEST_PICK_WEIGHT))

            // 운동 이름 · 부위. 타이머 중에는 운동을 바꿀 수 없어 ◀ ▶ 를 숨긴다
            views.setTextViewText(
                R.id.widget_exercise_name,
                state.category?.let { context.getString(R.string.widget_exercise_title, DefaultExerciseGuides.displayName(context, state.exerciseName), context.getString(categoryLabel(it))) }
                    ?: context.getString(R.string.widget_no_exercise),
            )
            val arrows = if (state.inSession || !state.hasExercise) View.INVISIBLE else View.VISIBLE
            views.setViewVisibility(R.id.widget_prev, arrows)
            views.setViewVisibility(R.id.widget_next, arrows)

            // 값: 근력은 세트 · 횟수 · 무게, 유산소는 분
            val strength = if (state.isCardio) View.GONE else View.VISIBLE
            views.setViewVisibility(R.id.widget_sets_group, strength)
            views.setViewVisibility(R.id.widget_reps_group, strength)
            views.setViewVisibility(R.id.widget_weight_group, strength)
            views.setViewVisibility(R.id.widget_minutes_group, if (state.isCardio && !state.inSession) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.widget_sets_value, context.getString(R.string.widget_sets_value, state.sets))
            views.setTextViewText(R.id.widget_reps_value, context.getString(R.string.widget_reps_value, state.reps))
            views.setTextViewText(
                R.id.widget_weight_value,
                state.weightKg?.let { context.getString(R.string.widget_weight_value, WorkoutInputs.formatKg(it)) }
                    ?: context.getString(R.string.widget_bodyweight),
            )
            views.setTextViewText(R.id.widget_minutes_value, context.getString(R.string.widget_minutes_value, state.minutes))

            // 상태 · 타이머
            val now = AppClock.now()
            val elapsedNow = SystemClock.elapsedRealtime()
            val status: String
            var timerText = context.getString(R.string.widget_start)
            var chronometer = false
            when (state.phase) {
                QuickLogState.Phase.IDLE -> status = state.savedSummary?.let { context.getString(R.string.widget_saved, it) }
                    ?: context.getString(R.string.widget_hint_idle)
                QuickLogState.Phase.EXERCISING -> {
                    status = if (state.isCardio) context.getString(R.string.widget_status_cardio)
                    else context.getString(R.string.widget_status_exercising, state.currentSet, state.sets)
                    timerText = context.getString(if (state.isCardio) R.string.widget_end_cardio else R.string.widget_end_set)
                    views.setChronometer(R.id.widget_chronometer, elapsedNow - (now - state.phaseStartedAt), null, true)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) views.setChronometerCountDown(R.id.widget_chronometer, false)
                    chronometer = true
                }
                QuickLogState.Phase.RESTING -> {
                    status = context.getString(R.string.widget_status_resting, state.currentSet, state.sets)
                    timerText = context.getString(R.string.widget_next_set)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        // 남은 휴식 시간이 줄어든다
                        views.setChronometer(R.id.widget_chronometer, elapsedNow + (state.restEndsAt - now), null, true)
                        views.setChronometerCountDown(R.id.widget_chronometer, true)
                    } else {
                        // Android 6: 줄어드는 표시가 없어 쉰 시간을 보여 준다
                        views.setChronometer(R.id.widget_chronometer, elapsedNow - (now - state.phaseStartedAt), null, true)
                    }
                    chronometer = true
                }
                QuickLogState.Phase.READY -> {
                    status = when {
                        // 모든 세트(유산소는 한 번)를 끝냄 → [입력하기] 를 기다림
                        state.isComplete && state.isCardio -> context.getString(R.string.widget_status_cardio_done)
                        state.isComplete -> context.getString(R.string.widget_status_all_done)
                        else -> context.getString(R.string.widget_status_ready, state.currentSet, state.sets)
                    }
                    timerText = context.getString(R.string.widget_next_set)
                }
            }
            if (!chronometer) views.setChronometer(R.id.widget_chronometer, elapsedNow, null, false)
            views.setViewVisibility(R.id.widget_chronometer, if (chronometer) View.VISIBLE else View.GONE)
            views.setTextViewText(R.id.widget_status, status)
            views.setTextViewText(R.id.widget_timer_button, timerText)
            views.setViewVisibility(R.id.widget_cancel, if (state.inSession) View.VISIBLE else View.GONE)
            val usable = if (state.hasExercise) View.VISIBLE else View.INVISIBLE
            // 모든 세트를 끝냈으면 타이머 버튼은 숨기고 [입력하기] 만 (세트를 늘리면 [다음 세트] 가 다시 보인다)
            views.setViewVisibility(R.id.widget_timer_button, if (state.isComplete) View.INVISIBLE else usable)
            views.setViewVisibility(R.id.widget_save, usable)
            return views
        }

        fun categoryLabel(category: ExerciseCategory): Int = when (category) {
            ExerciseCategory.CHEST -> R.string.category_chest
            ExerciseCategory.BACK -> R.string.category_back
            ExerciseCategory.LEG -> R.string.category_leg
            ExerciseCategory.ARM -> R.string.category_arm
            ExerciseCategory.ABS -> R.string.category_abs
            ExerciseCategory.CARDIO -> R.string.category_cardio
        }

        private fun broadcastIntent(context: Context, widgetId: Int, action: String, index: Int): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                widgetId * REQUEST_STRIDE + index,
                Intent(context, QuickLogWidget::class.java).setAction(action)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun pickerIntent(context: Context, widgetId: Int, mode: String, request: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                widgetId * REQUEST_STRIDE + request,
                QuickLogPickerActivity.intent(context, widgetId, mode),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun openAppIntent(context: Context, widgetId: Int): PendingIntent =
            PendingIntent.getActivity(
                context,
                widgetId * REQUEST_STRIDE + REQUEST_OPEN_APP,
                Intent(context, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        // ---------- 휴식 알람 · 알림 ----------

        private fun restAlarmIntent(context: Context, widgetId: Int, phaseStartedAt: Long?): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                widgetId * REQUEST_STRIDE + REQUEST_REST_ALARM,
                Intent(context, QuickLogWidget::class.java).setAction(ACTION_REST_DONE)
                    .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                    .apply { phaseStartedAt?.let { putExtra(EXTRA_PHASE_STARTED_AT, it) } },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )

        private fun scheduleRestAlarm(context: Context, widgetId: Int, state: QuickLogState) {
            val manager = context.getSystemService(AlarmManager::class.java)
            val intent = restAlarmIntent(context, widgetId, state.phaseStartedAt)
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, state.restEndsAt, intent)
            } else {
                manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, state.restEndsAt, intent)
            }
        }

        private fun cancelRestAlarm(context: Context, widgetId: Int) {
            context.getSystemService(AlarmManager::class.java).cancel(restAlarmIntent(context, widgetId, null))
        }

        /** 휴식 끝: 진동 + 알림 ("휴식 끝! 벤치프레스 2세트를 시작하세요"). 알림 권한이 없으면 진동만 */
        private fun alertRestDone(context: Context, state: QuickLogState) {
            vibrate(context)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
            ) return
            createRestChannel(context)
            val notification = NotificationCompat.Builder(context, REST_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_notification_workout)
                .setContentTitle(context.getString(R.string.widget_rest_done_title))
                .setContentText(context.getString(R.string.widget_rest_done_text, DefaultExerciseGuides.displayName(context, state.exerciseName), state.currentSet))
                .setAutoCancel(true)
                .setTimeoutAfter(5 * 60_000L)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()
            NotificationManagerCompat.from(context).notify(REST_NOTIFICATION_ID, notification)
        }

        private fun clearRestNotification(context: Context) {
            NotificationManagerCompat.from(context).cancel(REST_NOTIFICATION_ID)
        }

        private fun createRestChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val channel = NotificationChannel(
                REST_CHANNEL_ID,
                context.getString(R.string.widget_rest_channel_name),
                NotificationManager.IMPORTANCE_HIGH,
            ).apply { description = context.getString(R.string.widget_rest_channel_description) }
            context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }

        private fun vibrate(context: Context) {
            val vibrator = context.getSystemService(Vibrator::class.java) ?: return
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(longArrayOf(0, 300, 150, 300), -1))
            } else {
                @Suppress("DEPRECATION")
                vibrator.vibrate(longArrayOf(0, 300, 150, 300), -1)
            }
        }

        private fun toast(context: Context, text: String) {
            android.os.Handler(android.os.Looper.getMainLooper()).post { Toast.makeText(context, text, Toast.LENGTH_LONG).show() }
        }
    }
}
