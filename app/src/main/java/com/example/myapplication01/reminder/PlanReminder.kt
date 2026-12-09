package com.example.myapplication01.reminder

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.annotation.VisibleForTesting
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.PlanAlarmEntity
import com.example.myapplication01.data.db.WorkoutPlanEntity
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.Calendar

/**
 * 운동 계획 알림: 달력에서 계획한 날, 정한 시각(기본 오전 8:00)에 그날 할 운동을 알려 준다.
 *   예) "오늘의 운동 계획 3개" / "벤치프레스 3세트 × 10회 · 스쿼트 3세트 × 12회 · 달리기 30분"
 *
 * - 예약은 **다음에 울릴 알림 하나만** 걸어 둔다. 울리면 알림을 띄우고 그다음 것을 다시 건다.
 *   계획 · 알림을 바꿀 때, 로그인 · 재부팅 때도 [sync] 로 다시 건다. 로그아웃은 [cancelAll] 로 바로 멈춘다.
 * - 정확한 시각 알람을 쓸 수 있는 기기면 그 시각에, 아니면 절전 상태에서 조금 늦을 수 있는 일반 알람.
 * - 누르면 앱을 열어 입력하기 › Health(운동 목록)을 보여 준다.
 */
object PlanReminder {

    const val CHANNEL_ID = "workout_plan"
    const val NOTIFICATION_ID = 1003
    const val ACTION_FIRE = "com.example.myapplication01.action.PLAN_REMINDER"
    const val EXTRA_DATE = "date"
    private const val REQUEST_CODE = 5000
    private const val OPEN_REQUEST_CODE = 2
    private const val TAG = "PlanReminder"

    const val DEFAULT_HOUR = 8
    const val DEFAULT_MINUTE = 0

    /** sync 를 화면과 상관없이 실행할 범위. 테스트에서는 바로 실행되는 범위로 바꿔 끼운다 */
    @VisibleForTesting
    var scope: CoroutineScope = CoroutineScope(SupervisorJob() + AppDispatchers.io)

    /** yyyy-MM-dd + 시:분 → 그 시각(이 기기 시간대) */
    fun triggerAt(date: String, hour: Int, minute: Int): Long = Calendar.getInstance().apply {
        clear()
        set(date.substring(0, 4).toInt(), date.substring(5, 7).toInt() - 1, date.substring(8, 10).toInt(), hour, minute, 0)
    }.timeInMillis

    // ---------- 예약 ----------

    /** 지금 로그인한 계정의, 아직 지나지 않은 가장 이른 계획 알림 (계획이 남아 있는 날만). 없으면 null */
    suspend fun next(context: Context): PlanAlarmEntity? {
        val ownerId = OwnerId.current(context) ?: return null
        val now = AppClock.now()
        return AppDatabase.getInstance(context).workoutPlanDao().getAlarmsFrom(ownerId, AppClock.today())
            .firstOrNull { triggerAt(it.date, it.hour, it.minute) > now }
    }

    /** 다음 알림 하나를 건다 (없으면 취소) */
    suspend fun sync(context: Context) {
        val next = next(context)
        if (next == null) cancel(context) else schedule(context, next)
    }

    /** 화면 · 리시버에서 기다리지 않고 sync */
    fun syncLater(context: Context) {
        val appContext = context.applicationContext
        scope.launch {
            try {
                sync(appContext)
            } catch (e: Exception) {
                Log.e(TAG, "계획 알림 예약 실패", e)
            }
        }
    }

    private fun schedule(context: Context, alarm: PlanAlarmEntity) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val at = triggerAt(alarm.date, alarm.hour, alarm.minute)
        val intent = alarmIntent(context, alarm.date)
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()) {
            manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        } else {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, intent)
        }
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, null))
    }

    /** 로그아웃: 예약 취소 + 떠 있는 알림 지우기 */
    fun cancelAll(context: Context) {
        cancel(context)
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** requestCode 하나 → 늘 하나만 걸려 있다 (날짜는 extra 로) */
    private fun alarmIntent(context: Context, date: String?): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_FIRE).apply { date?.let { putExtra(EXTRA_DATE, it) } },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // ---------- 알림 ----------

    fun title(context: Context, count: Int): String =
        context.resources.getQuantityString(R.plurals.plan_reminder_title, count, count)

    /** "벤치프레스 3세트 × 10회 · 달리기 30분" */
    fun message(context: Context, plans: List<WorkoutPlanEntity>): String =
        plans.joinToString(" · ") { "${DefaultExerciseGuides.displayName(context, it.exerciseName)} ${it.amountText(context)}" }

    /**
     * 알람이 울렸을 때: 그날 계획이 남아 있고 알림이 켜져 있으면 띄우고, 다음 알림을 건다.
     * @return 띄운 알림 문구. 띄우지 않았으면 null (로그아웃 · 계획을 지움 · 알림을 끔 · 권한 없음)
     */
    suspend fun fire(context: Context, date: String?): String? {
        try {
            val ownerId = OwnerId.current(context) ?: return null
            if (date == null || date != AppClock.today()) return null // 날짜가 바뀐 뒤 늦게 울린 알람은 띄우지 않는다
            val dao = AppDatabase.getInstance(context).workoutPlanDao()
            if (dao.getAlarm(ownerId, date) == null) return null
            val plans = dao.getDay(ownerId, date)
            if (plans.isEmpty()) return null
            val text = message(context, plans)
            return if (notify(context, plans, text)) text else null
        } finally {
            sync(context) // 다음 계획 알림
        }
    }

    private fun notify(context: Context, plans: List<WorkoutPlanEntity>, text: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            OPEN_REQUEST_CODE,
            Intent(context, LoginActivity::class.java)
                .putExtra(LoginActivity.EXTRA_OPEN_HEALTH, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val lines = plans.joinToString("\n") { "• ${DefaultExerciseGuides.displayName(context, it.exerciseName)} ${it.amountText(context)}" }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_workout)
            .setContentTitle(title(context, plans.size))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(lines))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.plan_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.plan_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
