package com.example.myapplication01.reminder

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
import androidx.core.os.bundleOf
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.ui.activity.LoginActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager

/**
 * 식사 알림 (README "식사 알림", 2차 기획 D-2).
 * 정보 수정에서 정한 끼니(아침 · 점심 · 저녁)마다 정한 시각에 확인해서,
 * **오늘 그 끼니가 비어 있으면** 알림을 띄운다.
 *   예) "점심 기록을 남겨 볼까요? 사진만 먼저 넣어 두어도 돼요"
 *
 * - 비어 있음 = 그 끼니의 식사(meal)가 없음. 음식 · 사진 · "안 먹음" 중 하나라도 있으면 식사가 있다
 *   (DietRepository 는 셋 다 없어진 식사를 지운다).
 * - 예약: 운동 알림과 같은 AlarmManager 일반 알람, 끼니마다 따로. 울리면 다음 날 같은 시각으로 다시 예약.
 * - 알림은 하나만: 새 끼니 알림이 앞 알림을 대신한다. 그 끼니를 기록하면 [clearIfRecorded] 로 지운다.
 * - 누르면 앱을 열어 입력하기 › Diet 를 보여준다.
 */
object MealReminder {

    const val CHANNEL_ID = "meal_reminder"
    const val NOTIFICATION_ID = 1002
    const val ACTION_CHECK = "com.example.myapplication01.action.MEAL_REMINDER"
    const val EXTRA_MEAL_TYPE = "meal_type"
    const val EXTRA_DATE = "date"
    private const val REQUEST_CODE_BASE = 3000
    private const val OPEN_REQUEST_CODE = 1

    /** 알림이 있는 끼니 (간식은 안 먹는 날이 많아 알림 없음) */
    val MEALS = listOf(MealType.BREAKFAST, MealType.LUNCH, MealType.DINNER)

    // ---------- 예약 ----------

    /** 현재 로그인한 계정의 설정대로 끼니마다 예약하거나(켜짐) 취소한다(꺼짐 · 로그아웃) */
    fun sync(context: Context) {
        val settings = if (PreferenceManager.isLoggedIn(context)) PreferenceManager.getMealReminder(context) else null
        MEALS.forEach { type ->
            val alarm = settings?.meals?.get(type)
            if (settings?.enabled == true && alarm?.on == true) schedule(context, type, alarm.hour, alarm.minute) else cancel(context, type)
        }
    }

    fun schedule(context: Context, type: MealType, hour: Int, minute: Int) {
        val at = WorkoutReminder.nextTriggerAt(AppClock.now(), hour, minute)
        context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, alarmIntent(context, type))
    }

    fun cancel(context: Context, type: MealType) {
        context.getSystemService(AlarmManager::class.java).cancel(alarmIntent(context, type))
    }

    /** 로그아웃: 모든 끼니 예약 취소 + 떠 있는 알림 지우기 */
    fun cancelAll(context: Context) {
        MEALS.forEach { cancel(context, it) }
        NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    /** 끼니마다 다른 requestCode → 서로 덮어쓰지 않는 알람 3개 */
    private fun alarmIntent(context: Context, type: MealType): PendingIntent =
        PendingIntent.getBroadcast(
            context,
            REQUEST_CODE_BASE + type.ordinal,
            Intent(context, ReminderReceiver::class.java).setAction(ACTION_CHECK).putExtra(EXTRA_MEAL_TYPE, type.name),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

    // ---------- 확인 · 알림 ----------

    fun title(context: Context, type: MealType): String = context.getString(R.string.meal_reminder_title, type.label(context))

    fun message(context: Context, type: MealType): String = context.getString(R.string.meal_reminder_message, type.label(context))

    /**
     * 지금 그 끼니 알림을 띄울지 확인하고, 띄울 조건이면 띄운다.
     * @return 띄운 알림 문구. 조건이 아니면(꺼짐 · 로그아웃 · 이미 기록함) null
     */
    suspend fun check(context: Context, type: MealType): String? {
        if (type !in MEALS) return null
        val ownerId = OwnerId.current(context) ?: return null
        val settings = PreferenceManager.getMealReminder(context)
        if (!settings.enabled || settings.meals[type]?.on != true) return null
        val today = AppClock.today()
        if (AppDatabase.getInstance(context).mealDao().getMeal(ownerId, today, type) != null) return null
        val text = message(context, type)
        return if (notify(context, type, today, text)) text else null
    }

    /**
     * 떠 있는 식사 알림이 date 의 recorded 끼니 것이면 지운다 (Diet 화면에서 그 끼니를 기록했을 때).
     */
    fun clearIfRecorded(context: Context, date: String, recorded: Set<MealType>) {
        if (recorded.isEmpty()) return
        val shown = context.getSystemService(NotificationManager::class.java).activeNotifications
            .firstOrNull { it.id == NOTIFICATION_ID } ?: return
        val extras = shown.notification.extras
        val type = extras.getString(EXTRA_MEAL_TYPE)?.let { runCatching { MealType.valueOf(it) }.getOrNull() } ?: return
        if (extras.getString(EXTRA_DATE) == date && type in recorded) NotificationManagerCompat.from(context).cancel(NOTIFICATION_ID)
    }

    private fun notify(context: Context, type: MealType, date: String, text: String): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return false
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            OPEN_REQUEST_CODE,
            Intent(context, LoginActivity::class.java)
                .putExtra(LoginActivity.EXTRA_OPEN_DIET, true)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_meal)
            .setContentTitle(title(context, type))
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .addExtras(bundleOf(EXTRA_MEAL_TYPE to type.name, EXTRA_DATE to date))
            .build()
        NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        return true
    }

    private fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.meal_reminder_channel_name),
            NotificationManager.IMPORTANCE_DEFAULT,
        ).apply { description = context.getString(R.string.meal_reminder_channel_description) }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }
}
