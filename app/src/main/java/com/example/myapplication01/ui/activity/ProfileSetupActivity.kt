package com.example.myapplication01.ui.activity

import com.example.myapplication01.ui.calendar.DisplayDates
import kotlinx.coroutines.launch
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.data.profile.BodyProfiles
import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.databinding.MealReminderRowBinding
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.reminder.WorkoutReminder
import androidx.appcompat.widget.SwitchCompat
import androidx.appcompat.app.AppCompatActivity
import com.example.myapplication01.R
import com.example.myapplication01.databinding.ActivityProfileSetupBinding
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex

/**
 * 나이/키/몸무게/성별 입력 화면.
 * - 첫 로그인 시: 한 번 입력 후 메인으로 이동
 * - 수정 모드([editIntent]): 저장된 값을 채워서 보여주고, 저장하면 이전 화면(프로필)으로 돌아감
 * BMI 는 입력받지 않고 키/몸무게로 계산한다.
 * 수정 모드에서는 운동 알림(며칠 쉬면 · 매일 몇 시에)과 식사 알림(끼니마다 켜기 · 시각)도 설정한다.
 */
class ProfileSetupActivity : AppCompatActivity() {

    private lateinit var binding: ActivityProfileSetupBinding
    private val isEditMode by lazy { intent.getBooleanExtra(EXTRA_EDIT_MODE, false) }

    // 운동 알림 입력 중인 값 (저장 버튼을 눌러야 저장)
    private var reminderHour = PreferenceManager.DEFAULT_REMINDER_HOUR
    private var reminderMinute = 0

    // 식사 알림 입력 중인 값 (끼니마다 켜짐 · 시각, 저장 버튼을 눌러야 저장)
    private val mealAlarms = LinkedHashMap(PreferenceManager.DEFAULT_MEAL_ALARMS)

    /** 권한을 요청한 스위치 (운동 알림 / 식사 알림) */
    private var permissionSwitch: SwitchCompat? = null

    /** Android 13+ 알림 권한 요청 결과. 거부하면 요청한 알림 스위치를 다시 끈다 */
    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (!granted) {
                val meal = permissionSwitch === binding.mealReminderSwitch
                (if (meal) binding.mealReminderSwitch else binding.reminderSwitch).isChecked = false
                Toast.makeText(
                    this,
                    if (meal) R.string.meal_reminder_permission_denied else R.string.reminder_permission_denied,
                    Toast.LENGTH_LONG,
                ).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityProfileSetupBinding.inflate(layoutInflater)
        setContentView(binding.root)

        PreferenceManager.getName(this)?.let {
            binding.greetingText.text = getString(R.string.profile_greeting, it)
        }

        if (isEditMode) {
            setTitle(R.string.profile_edit_title)
            binding.descriptionText.setText(R.string.profile_edit_description)
            binding.saveButton.setText(R.string.profile_edit_save)
            // 화면 회전 등으로 재생성될 때는 사용자가 입력 중이던 값을 유지
            if (savedInstanceState == null) fillSavedProfile()
            setupReminder(savedInstanceState)
            setupMealReminder(savedInstanceState)
        }

        binding.saveButton.setOnClickListener { save() }
    }

    /** 저장된 신체 정보(암호화된 DB)를 입력칸에 채운다. */
    private fun fillSavedProfile() {
        lifecycleScope.launch {
            val p = BodyProfiles.get(this@ProfileSetupActivity) ?: return@launch
            binding.ageInput.setText(p.age.toString())
            binding.heightInput.setText(formatNumber(p.heightCm))
            binding.weightInput.setText(formatNumber(p.weightKg))
            when (p.sex) {
                Sex.MALE -> binding.maleRadio.isChecked = true
                Sex.FEMALE -> binding.femaleRadio.isChecked = true
            }
        }
    }

    // ---------- 운동 알림 ----------

    private fun setupReminder(savedInstanceState: Bundle?) {
        binding.reminderSection.visibility = android.view.View.VISIBLE
        val saved = PreferenceManager.getReminder(this)
        reminderHour = savedInstanceState?.getInt(STATE_HOUR) ?: saved.hour
        reminderMinute = savedInstanceState?.getInt(STATE_MINUTE) ?: saved.minute

        binding.reminderDaysSpinner.adapter = ArrayAdapter(
            this,
            android.R.layout.simple_spinner_dropdown_item,
            REMINDER_DAY_CHOICES.map { getString(R.string.reminder_days_item, it) },
        )
        if (savedInstanceState == null) {
            binding.reminderSwitch.isChecked = saved.enabled
            binding.reminderDaysSpinner.setSelection(REMINDER_DAY_CHOICES.indexOf(saved.days).coerceAtLeast(0))
        }
        binding.reminderDaysSpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onItemSelected(parent: AdapterView<*>?, view: android.view.View?, position: Int, id: Long) = showReminder()
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
        }
        binding.reminderSwitch.setOnCheckedChangeListener { _, on ->
            if (on) askNotificationPermission(binding.reminderSwitch)
            showReminder()
        }
        binding.reminderTimeButton.setOnClickListener {
            TimePickerDialog(this, { _, hour, minute ->
                reminderHour = hour
                reminderMinute = minute
                showReminder()
            }, reminderHour, reminderMinute, false).show()
        }
        showReminder()
    }

    private fun selectedReminderDays(): Int =
        REMINDER_DAY_CHOICES.getOrElse(binding.reminderDaysSpinner.selectedItemPosition) { PreferenceManager.DEFAULT_REMINDER_DAYS }

    /** 스위치가 꺼져 있으면 날 수 · 시각을 흐리게 하고 누를 수 없게 한다 */
    private fun showReminder() {
        val on = binding.reminderSwitch.isChecked
        val time = formatTime(reminderHour, reminderMinute)
        binding.reminderTimeButton.text = time
        listOf(binding.reminderDaysSpinner, binding.reminderTimeButton).forEach { it.isEnabled = on }
        listOf(binding.reminderDaysRow, binding.reminderTimeRow).forEach { it.alpha = if (on) 1f else 0.4f }
        binding.reminderSummary.text = if (on) getString(R.string.reminder_summary, selectedReminderDays(), time) else ""
        binding.reminderSummary.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
    }

    private fun askNotificationPermission(from: SwitchCompat) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            permissionSwitch = from
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    // ---------- 식사 알림 ----------

    private fun mealRow(type: MealType): MealReminderRowBinding = when (type) {
        MealType.BREAKFAST -> binding.mealReminderBreakfast
        MealType.LUNCH -> binding.mealReminderLunch
        else -> binding.mealReminderDinner
    }

    private fun setupMealReminder(savedInstanceState: Bundle?) {
        binding.mealReminderSection.visibility = android.view.View.VISIBLE
        val saved = PreferenceManager.getMealReminder(this)
        MealReminder.MEALS.forEach { type ->
            val restored = savedInstanceState?.getIntArray(STATE_MEAL_PREFIX + type.name)
            mealAlarms[type] = restored?.let { PreferenceManager.MealAlarm(it[0] == 1, it[1], it[2]) } ?: saved.meals.getValue(type)
        }
        if (savedInstanceState == null) binding.mealReminderSwitch.isChecked = saved.enabled
        binding.mealReminderSwitch.setOnCheckedChangeListener { _, on ->
            if (on) askNotificationPermission(binding.mealReminderSwitch)
            showMealReminder()
        }
        MealReminder.MEALS.forEach { type ->
            val row = mealRow(type)
            row.mealCheck.text = type.label(this@ProfileSetupActivity)
            row.mealCheck.isChecked = mealAlarms.getValue(type).on
            row.mealCheck.setOnCheckedChangeListener { _, checked ->
                mealAlarms[type] = mealAlarms.getValue(type).copy(on = checked)
                showMealReminder()
            }
            row.mealTimeButton.setOnClickListener {
                val alarm = mealAlarms.getValue(type)
                TimePickerDialog(this, { _, hour, minute ->
                    mealAlarms[type] = mealAlarms.getValue(type).copy(hour = hour, minute = minute)
                    showMealReminder()
                }, alarm.hour, alarm.minute, false).show()
            }
        }
        showMealReminder()
    }

    /** 전체 스위치가 꺼져 있으면 끼니 줄을 흐리게 · 누를 수 없게. 끼니가 꺼져 있으면 그 시각만 누를 수 없게 */
    private fun showMealReminder() {
        val on = binding.mealReminderSwitch.isChecked
        MealReminder.MEALS.forEach { type ->
            val row = mealRow(type)
            val alarm = mealAlarms.getValue(type)
            row.mealTimeButton.text = formatTime(alarm.hour, alarm.minute)
            row.mealCheck.isEnabled = on
            row.mealTimeButton.isEnabled = on && alarm.on
            row.root.alpha = if (on) 1f else 0.4f
        }
        val chosen = MealReminder.MEALS.filter { mealAlarms.getValue(it).on }
        binding.mealReminderSummary.text = when {
            !on -> ""
            chosen.isEmpty() -> getString(R.string.meal_reminder_summary_none)
            else -> getString(
                R.string.meal_reminder_summary,
                chosen.joinToString(" · ") {
                    val alarm = mealAlarms.getValue(it)
                    getString(R.string.meal_reminder_summary_item, it.label(this@ProfileSetupActivity), formatTime(alarm.hour, alarm.minute))
                },
            )
        }
        binding.mealReminderSummary.visibility = if (on) android.view.View.VISIBLE else android.view.View.GONE
    }

    /** 식사 알림 저장 + 끼니별 예약 / 취소 */
    private fun saveMealReminder() {
        PreferenceManager.saveMealReminder(
            this,
            PreferenceManager.MealReminderSettings(enabled = binding.mealReminderSwitch.isChecked, meals = LinkedHashMap(mealAlarms)),
        )
        MealReminder.sync(this)
    }

    /** 운동 알림 저장 + 매일 알림 예약 / 취소 */
    private fun saveReminder() {
        val before = PreferenceManager.getReminder(this)
        val on = binding.reminderSwitch.isChecked
        PreferenceManager.saveReminder(
            this,
            PreferenceManager.ReminderSettings(
                enabled = on,
                days = selectedReminderDays(),
                hour = reminderHour,
                minute = reminderMinute,
                // 새로 켤 때만 "켠 날"을 오늘로 (운동 기록이 없을 때 이 날부터 센다)
                since = if (on && !before.enabled) AppClock.today() else before.since,
            ),
        )
        WorkoutReminder.sync(this)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_HOUR, reminderHour)
        outState.putInt(STATE_MINUTE, reminderMinute)
        mealAlarms.forEach { (type, alarm) ->
            outState.putIntArray(STATE_MEAL_PREFIX + type.name, intArrayOf(if (alarm.on) 1 else 0, alarm.hour, alarm.minute))
        }
    }

    /** 175.0 -> "175", 175.5 -> "175.5" */
    private fun formatNumber(value: Float): String =
        if (value % 1f == 0f) value.toInt().toString() else value.toString()

    private fun save() {
        val age = readNumber(binding.ageInput, 1f, 120f, getString(R.string.profile_label_age))?.toInt() ?: return
        val height = readNumber(binding.heightInput, 50f, 250f, getString(R.string.profile_label_height)) ?: return
        val weight = readNumber(binding.weightInput, 10f, 300f, getString(R.string.profile_label_weight)) ?: return

        val sex = when (binding.sexGroup.checkedRadioButtonId) {
            R.id.maleRadio -> Sex.MALE
            R.id.femaleRadio -> Sex.FEMALE
            else -> {
                Toast.makeText(this, R.string.profile_sex_required, Toast.LENGTH_SHORT).show()
                return
            }
        }

        if (isEditMode) {
            saveReminder()
            saveMealReminder()
        }

        binding.saveButton.isEnabled = false // 저장 중 두 번 누르기 막기
        lifecycleScope.launch {
            BodyProfiles.save(this@ProfileSetupActivity, age, height, weight, sex)
            if (isEditMode) {
                Toast.makeText(this@ProfileSetupActivity, R.string.profile_edit_saved, Toast.LENGTH_SHORT).show()
            } else {
                startActivity(Intent(this@ProfileSetupActivity, MainActivity::class.java))
            }
            finish()
        }
    }

    /** 입력값을 숫자로 읽고 범위를 검사한다. 잘못되면 에러를 표시하고 null 반환. */
    private fun readNumber(input: EditText, min: Float, max: Float, label: String): Float? {
        val value = input.text.toString().trim().toFloatOrNull()
        if (value == null || value < min || value > max) {
            input.error = getString(R.string.profile_number_invalid, label, min.toInt(), max.toInt())
            input.requestFocus()
            return null
        }
        return value
    }

    companion object {
        private const val EXTRA_EDIT_MODE = "extra_edit_mode"
        private const val STATE_HOUR = "reminder_hour"
        private const val STATE_MINUTE = "reminder_minute"
        private const val STATE_MEAL_PREFIX = "meal_reminder_"

        /** 고를 수 있는 "운동을 쉰 날 수" */
        val REMINDER_DAY_CHOICES = (1..7).toList()

        /** 20:00 → "오후 8:00" / "8:00 PM", 7:05 → "오전 7:05" (기기 언어) */
        fun formatTime(hour: Int, minute: Int): String = DisplayDates.time(hour, minute)

        /** 프로필 화면에서 정보 수정용으로 열 때 사용 */
        fun editIntent(context: Context): Intent =
            Intent(context, ProfileSetupActivity::class.java).putExtra(EXTRA_EDIT_MODE, true)
    }
}
