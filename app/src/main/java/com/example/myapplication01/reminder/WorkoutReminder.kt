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
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.load.Recommender
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.ui.body.TrainerMessages
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.flow.first
import java.util.Calendar

/**
 * 운동 알림 (README "운동 알림").
 * 정보 수정에서 정한 시각에 매일 한 번 확인해서, 마지막 운동일로부터 정한 날 수 이상 지났으면
 * 오늘의 추천 운동과 함께 알림을 띄운다.
 *   예) "운동을 안 한 지 3일이 지났습니다. 오늘은 벤치프레스를 하는 게 어떨까요?"
 *
 * - 예약: AlarmManager 일반 알람(정확한 알람 권한 불필요 — 몇 분 늦을 수 있음). 울리면 다음 날 같은 시각으로 다시 예약.
 * - 재부팅 · 앱 업데이트 · 앱 실행 시 [sync] 로 현재 계정 설정에 맞춰 다시 예약한다.
 * - 운동 기록이 하나도 없으면 알림을 켠 날부터 센다.
 */
object WorkoutReminder {

    const val CHANNEL_ID = "workout_reminder"
    const val NOTIFICATION_ID = 1001
    const val ACTION_CHECK = "com.example.myapplication01.action.WORKOUT_REMINDER"
    private const val REQUEST_CODE = 2001

    // ---------- 예약 ----------

    /** now 이후 처음 오는 hour:minute (오늘 그 시각이 지났으면 내일) */
    fun nextTriggerAt(now: Long, hour: Int, minute: Int): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = now
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        if (calendar.timeInMillis <= now) calendar.add(Calendar.DAY_OF_MONTH, 1)
        return calendar.timeInMillis
    }

    /** 현재 로그인한 계정의 설정대로 예약하거나(켜짐) 취소한다(꺼짐 · 로그아웃) */
    fun sync(context: Context) {
        val settings = if (PreferenceManager.isLoggedIn(context)) PreferenceManager.getReminder(context) else null
        if (settings?.enabled == true) schedule(context, settings.hour, settings.minute) else cancel(context)
    }

    fun schedule(context: Context, hour: Int, minute: Int) {
        val alarmManager = context.getSystemService(AlarmManager::class.java)
        val at = nextTriggerAt(AppClock.now(), hour, minute)
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(context))
    }

    fun cancel(context: Context) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context))
    }

    private fun alarmIntent(context: Context): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_CHECK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // ---------- 확인 · 알림 ----------

    /** 알림 문구. exerciseName 이 없으면(추천할 운동이 없음) 가볍게 권한다 */
    fun message(context: Context, days: Int, exerciseName: String?): String =
        if (exerciseName == null) {
            context.resources.getQuantityString(R.plurals.workout_reminder_light, days, days)
        } else {
            context.resources.getQuantityString(
                R.plurals.workout_reminder_exercise, days, days, exerciseName, TrainerMessages.objectParticle(context, exerciseName),
            )
        }

    /**
     * 지금 알림을 띄울지 확인하고, 띄울 조건이면 띄운다.
     * @return 띄운 알림 문구. 조건이 아니면(꺼짐 · 로그아웃 · 아직 날 수가 안 됨) null
     */
    suspend fun check(context: Context): String? {
        val ownerId = OwnerId.current(context) ?: return null
        val settings = PreferenceManager.getReminder(context)
        if (!settings.enabled) return null

        val today = AppClock.today()
        val db = AppDatabase.getInstance(context)
        val records = db.workoutRecordDao()
        val last = records.getLastWorkoutDate(ownerId) ?: settings.since ?: return null
        val days = RecordDates.daysBetween(last, today)
        if (days < settings.days) return null

        // 프로필의 "오늘의 추천"과 같은 운동 (최근 며칠 운동을 안 했으니 회복 필요 · 오늘 한 부위 없음)
        val recommendation = Recommender.recommend(
            streaks = emptyMap(),
            lastTrained = records.observeLastTrained(ownerId).first().associate { it.category to it.lastDate },
            trainedToday = emptySet(),
            exercises = db.exerciseDao().observeVisible(ownerId).first(),
            random = Recommender.dailyRandom(ownerId, today),
        )
        val text = message(context, days, recommendation.exercise?.name?.let { DefaultExerciseGuides.displayName(context, it) })
        notify(context, text)
        return text
    }

    private fun notify(context: Context, text: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, LoginActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_workout)
            .setContentTitle(context.getString(R.string.reminder_notification_title))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.reminder_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
