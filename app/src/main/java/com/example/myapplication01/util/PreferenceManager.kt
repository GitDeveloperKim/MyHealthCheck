package com.example.myapplication01.util

import android.content.Context
import android.content.SharedPreferences
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.vo.Sex

/**
 * 로그인한 사용자 정보와 회원 신체 정보를 SharedPreferences 에 저장/조회한다.
 * 신체 정보는 계정(email)별로 저장되어 로그아웃 후 다시 로그인해도 유지된다.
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

    fun isProfileCompleted(context: Context): Boolean =
        prefs(context).getBoolean(profileKey(context, KEY_PROFILE_DONE), false)

    fun saveProfile(context: Context, age: Int, heightCm: Float, weightKg: Float, sex: Sex) {
        prefs(context).edit()
            .putInt(profileKey(context, KEY_AGE), age)
            .putFloat(profileKey(context, KEY_HEIGHT), heightCm)
            .putFloat(profileKey(context, KEY_WEIGHT), weightKg)
            .putString(profileKey(context, KEY_SEX), sex.name)
            .putBoolean(profileKey(context, KEY_PROFILE_DONE), true)
            .apply()
    }

    fun getAge(context: Context): Int = prefs(context).getInt(profileKey(context, KEY_AGE), 0)

    fun getHeightCm(context: Context): Float = prefs(context).getFloat(profileKey(context, KEY_HEIGHT), 0f)

    fun getWeightKg(context: Context): Float = prefs(context).getFloat(profileKey(context, KEY_WEIGHT), 0f)

    fun getSex(context: Context): Sex? =
        prefs(context).getString(profileKey(context, KEY_SEX), null)?.let { Sex.valueOf(it) }

    /** 권장 섭취량 계산용 신체 정보. 정보를 아직 넣지 않았거나 값이 이상하면 null */
    fun getBody(context: Context): EnergyCalculator.Body? {
        if (!isProfileCompleted(context)) return null
        val sex = getSex(context) ?: return null
        return EnergyCalculator.Body(getAge(context), getHeightCm(context), getWeightKg(context), sex)
            .takeIf { it.isValid }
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
}
