package com.example.myapplication01.util

import android.content.Context
import android.content.SharedPreferences
import androidx.annotation.VisibleForTesting
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.vo.Sex

/**
 * 로그인한 사용자 정보와 계정별 설정(알림 · 그림 색 · 신체 정보 입력 여부)을 SharedPreferences 에 저장/조회한다.
 * 신체 정보 값은 암호화된 DB 에 있다 (data/profile/BodyProfiles). 계정별 값은 로그아웃 후 다시 로그인해도 유지된다.
 */
object PreferenceManager {
    private const val PREFS_NAME = "user_prefs"
    private const val KEY_EMAIL = "email"
    private const val KEY_NAME = "name"
    private const val KEY_PHOTO_URL = "photo_url"

    private const val KEY_PROFILE_DONE = "profile_done"
    private const val KEY_AGE = "age"
    private const val KEY_HEIGHT = "height_cm"
    private const val KEY_WEIGHT = "weight_kg"
    private const val KEY_SEX = "sex"
    private const val KEY_BODY_COLORS = "body_colors"
    private const val KEY_REMINDER_ON = "reminder_on"
    private const val KEY_REMINDER_DAYS = "reminder_days"
    private const val KEY_REMINDER_HOUR = "reminder_hour"
    private const val KEY_REMINDER_MINUTE = "reminder_minute"
    private const val KEY_REMINDER_SINCE = "reminder_since"
    private const val KEY_MEAL_REMINDER_ON = "meal_reminder_on"

    private fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    // ---------- 로그인 정보 ----------

    fun saveUser(context: Context, email: String, name: String?, photoUrl: String?) {
        prefs(context).edit()
            .putString(KEY_EMAIL, email)
            .putString(KEY_NAME, name)
            .putString(KEY_PHOTO_URL, photoUrl)
            .apply()
    }

    fun isLoggedIn(context: Context): Boolean = getEmail(context) != null

    fun getEmail(context: Context): String? = prefs(context).getString(KEY_EMAIL, null)

    fun getName(context: Context): String? = prefs(context).getString(KEY_NAME, null)

    fun getPhotoUrl(context: Context): String? = prefs(context).getString(KEY_PHOTO_URL, null)

    /** 로그아웃: 로그인 정보만 지우고, 계정별 신체 정보는 남겨둔다. */
    fun clear(context: Context) {
        prefs(context).edit()
            .remove(KEY_EMAIL)
            .remove(KEY_NAME)
            .remove(KEY_PHOTO_URL)
            .apply()
    }

    // ---------- 회원 신체 정보 (계정별) ----------

    private fun profileKey(context: Context, key: String): String =
        "profile_${getEmail(context)}_$key"

    /**
     * 신체 정보를 넣었는지 (로그인 직후 입력 화면 · 메인 중 어디로 갈지). 값 자체는 암호화된 DB 에 있다 (BodyProfiles).
     * 옛 버전은 값과 함께 이 표시를 남겼으므로 그대로 쓴다.
     */
    fun isProfileCompleted(context: Context): Boolean =
        prefs(context).getBoolean(profileKey(context, KEY_PROFILE_DONE), false)

    fun markProfileCompleted(context: Context) {
        prefs(context).edit().putBoolean(profileKey(context, KEY_PROFILE_DONE), true).apply()
    }

    /** 옛 버전이 평문으로 남긴 신체 정보 — DB 로 옮기는 데만 쓴다. 없으면 null */
    class LegacyProfile(val age: Int, val heightCm: Float, val weightKg: Float, val sex: Sex)

    fun legacyProfile(context: Context): LegacyProfile? {
        val p = prefs(context)
        val sexKey = profileKey(context, KEY_SEX)
        if (!p.contains(sexKey)) return null
        val sex = runCatching { Sex.valueOf(p.getString(sexKey, null)!!) }.getOrNull() ?: return null
        return LegacyProfile(
            p.getInt(profileKey(context, KEY_AGE), 0),
            p.getFloat(profileKey(context, KEY_HEIGHT), 0f),
            p.getFloat(profileKey(context, KEY_WEIGHT), 0f),
            sex,
        )
    }

    /** 옛 평문 신체 정보 지우기 (넣었음 표시는 남긴다). 바로 디스크에 쓴다 */
    fun removeLegacyProfile(context: Context) {
        val p = prefs(context)
        val keys = listOf(KEY_AGE, KEY_HEIGHT, KEY_WEIGHT, KEY_SEX).map { profileKey(context, it) }
        if (keys.none(p::contains)) return
        p.edit().apply { keys.forEach(::remove) }.commit()
    }

    /** 테스트: 옛 버전처럼 평문으로 남긴다 */
    @VisibleForTesting
    fun saveLegacyProfileForTesting(context: Context, age: Int, heightCm: Float, weightKg: Float, sex: Sex) {
        prefs(context).edit()
            .putInt(profileKey(context, KEY_AGE), age)
            .putFloat(profileKey(context, KEY_HEIGHT), heightCm)
            .putFloat(profileKey(context, KEY_WEIGHT), weightKg)
            .putString(profileKey(context, KEY_SEX), sex.name)
            .putBoolean(profileKey(context, KEY_PROFILE_DONE), true)
            .commit()
    }

    /** 프로필 body 그림에 부위 색(부하 · 오늘 운동)을 덧칠할지 (계정별, 기본 켜짐) */
    fun isBodyColorsOn(context: Context): Boolean =
        prefs(context).getBoolean(profileKey(context, KEY_BODY_COLORS), true)

    fun setBodyColorsOn(context: Context, on: Boolean) {
        prefs(context).edit().putBoolean(profileKey(context, KEY_BODY_COLORS), on).apply()
    }

    // ---------- 운동 알림 (계정별) ----------

    /**
     * 운동 알림 설정.
     * @param days 이 날 수 이상 운동하지 않으면 알림 (1~7)
     * @param hour · minute 매일 확인 · 알림 시각
     * @param since 알림을 켠 날(yyyy-MM-dd). 운동 기록이 하나도 없으면 이 날부터 센다
     */
    data class ReminderSettings(
        val enabled: Boolean = false,
        val days: Int = DEFAULT_REMINDER_DAYS,
        val hour: Int = DEFAULT_REMINDER_HOUR,
        val minute: Int = 0,
        val since: String? = null,
    )

    const val DEFAULT_REMINDER_DAYS = 3
    const val DEFAULT_REMINDER_HOUR = 20

    fun getReminder(context: Context): ReminderSettings {
        val p = prefs(context)
        return ReminderSettings(
            enabled = p.getBoolean(profileKey(context, KEY_REMINDER_ON), false),
            days = p.getInt(profileKey(context, KEY_REMINDER_DAYS), DEFAULT_REMINDER_DAYS),
            hour = p.getInt(profileKey(context, KEY_REMINDER_HOUR), DEFAULT_REMINDER_HOUR),
            minute = p.getInt(profileKey(context, KEY_REMINDER_MINUTE), 0),
            since = p.getString(profileKey(context, KEY_REMINDER_SINCE), null),
        )
    }

    fun saveReminder(context: Context, settings: ReminderSettings) {
        prefs(context).edit()
            .putBoolean(profileKey(context, KEY_REMINDER_ON), settings.enabled)
            .putInt(profileKey(context, KEY_REMINDER_DAYS), settings.days)
            .putInt(profileKey(context, KEY_REMINDER_HOUR), settings.hour)
            .putInt(profileKey(context, KEY_REMINDER_MINUTE), settings.minute)
            .putString(profileKey(context, KEY_REMINDER_SINCE), settings.since)
            .apply()
    }

    // ---------- 식사 알림 (계정별) ----------

    /** 끼니 하나의 알림: 켜짐 여부 · 시각 */
    data class MealAlarm(val on: Boolean, val hour: Int, val minute: Int)

    /**
     * 식사 알림 설정.
     * @param enabled 전체 스위치 (꺼져 있으면 끼니 설정과 상관없이 알림 없음)
     * @param meals 아침 · 점심 · 저녁 각각 켜짐 · 시각 (간식은 알림 없음)
     */
    data class MealReminderSettings(
        val enabled: Boolean = false,
        val meals: Map<MealType, MealAlarm> = DEFAULT_MEAL_ALARMS,
    )

    /** 기본: 아침 오전 9:30 · 점심 오후 1:30 · 저녁 오후 8:00, 모두 켜짐 */
    val DEFAULT_MEAL_ALARMS: Map<MealType, MealAlarm> = linkedMapOf(
        MealType.BREAKFAST to MealAlarm(true, 9, 30),
        MealType.LUNCH to MealAlarm(true, 13, 30),
        MealType.DINNER to MealAlarm(true, 20, 0),
    )

    private fun mealKey(context: Context, type: MealType, key: String) = profileKey(context, "meal_reminder_${type.name}_$key")

    fun getMealReminder(context: Context): MealReminderSettings {
        val p = prefs(context)
        return MealReminderSettings(
            enabled = p.getBoolean(profileKey(context, KEY_MEAL_REMINDER_ON), false),
            meals = DEFAULT_MEAL_ALARMS.mapValues { (type, default) ->
                MealAlarm(
                    on = p.getBoolean(mealKey(context, type, "on"), default.on),
                    hour = p.getInt(mealKey(context, type, "hour"), default.hour),
                    minute = p.getInt(mealKey(context, type, "minute"), default.minute),
                )
            },
        )
    }

    fun saveMealReminder(context: Context, settings: MealReminderSettings) {
        val edit = prefs(context).edit().putBoolean(profileKey(context, KEY_MEAL_REMINDER_ON), settings.enabled)
        settings.meals.forEach { (type, alarm) ->
            edit.putBoolean(mealKey(context, type, "on"), alarm.on)
                .putInt(mealKey(context, type, "hour"), alarm.hour)
                .putInt(mealKey(context, type, "minute"), alarm.minute)
        }
        edit.apply()
    }
}
