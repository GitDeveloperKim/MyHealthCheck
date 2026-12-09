package com.example.myapplication01.ui.activity

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.ui.calendar.DisplayDates
import android.Manifest
import android.app.TimePickerDialog
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.LayoutInflater
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.PlanAlarmEntity
import com.example.myapplication01.data.db.WorkoutPlanEntity
import com.example.myapplication01.databinding.ActivityPlanBinding
import com.example.myapplication01.databinding.DialogPlanAmountBinding
import com.example.myapplication01.databinding.PlanItemBinding
import com.example.myapplication01.reminder.PlanReminder
import com.example.myapplication01.ui.CategoryStyle
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Calendar

/**
 * 운동 계획 화면 — 달력에서 오늘 이후 날짜를 눌렀을 때.
 * - [+ 운동 추가] → 운동 고르기 → 세트 · 횟수 (유산소는 분) → 계획에 넣기. 여러 개 넣을 수 있고 ✕ 로 뺀다.
 * - 그날 알림: 켜면 그날 정한 시각(기본 오전 8:00)에 계획한 운동을 알림으로 (PlanReminder).
 * - 바꾸는 즉시 DB 에 저장된다 (저장 버튼 없음).
 */
class PlanActivity : AppCompatActivity() {

    private lateinit var binding: ActivityPlanBinding
    private val date by lazy { intent.getStringExtra(EXTRA_DATE).orEmpty() }
    private val ownerId by lazy { OwnerId.current(this) }
    private val dao by lazy { AppDatabase.getInstance(this).workoutPlanDao() }

    /** 지난 날짜(오늘 포함)는 보기만 */
    private val editable get() = date > AppClock.today()

    /** 알림 시각: 켜져 있으면 저장된 값, 꺼져 있으면 켤 때 쓸 값 */
    private var alarmHour = PlanReminder.DEFAULT_HOUR
    private var alarmMinute = PlanReminder.DEFAULT_MINUTE
    private var alarmOn = false
    private var planCount = 0

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                saveAlarm(alarmHour, alarmMinute)
            } else {
                binding.planAlarmSwitch.isChecked = false
                Toast.makeText(this, R.string.plan_permission_denied, Toast.LENGTH_LONG).show()
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityPlanBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setTitle(R.string.plan_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (ownerId == null || date.length != 10) {
            finish()
            return
        }

        binding.planDateTitle.text = dateLabel(date)
        binding.addPlanButton.setOnClickListener { pickExercise() }
        binding.planAlarmSwitch.setOnClickListener { onAlarmSwitched(binding.planAlarmSwitch.isChecked) }
        binding.planAlarmTime.setOnClickListener { pickTime() }
        if (!editable) {
            binding.addPlanButton.visibility = View.GONE
            binding.planAlarmSection.visibility = View.GONE
        }
        showAlarm()
        observe()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean =
        if (item.itemId == android.R.id.home) { finish(); true } else super.onOptionsItemSelected(item)

    private fun observe() {
        val owner = ownerId ?: return
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) {
                combine(dao.observeDay(owner, date), dao.observeAlarm(owner, date)) { plans, alarm -> plans to alarm }
                    .collect { (plans, alarm) -> show(plans, alarm) }
            }
        }
    }

    private fun show(plans: List<WorkoutPlanEntity>, alarm: PlanAlarmEntity?) {
        planCount = plans.size
        binding.planCount.text = getString(R.string.plan_count, plans.size)
        binding.planEmpty.visibility = if (plans.isEmpty()) View.VISIBLE else View.GONE
        binding.planItems.removeAllViews()
        plans.forEach { plan ->
            val row = PlanItemBinding.inflate(LayoutInflater.from(this), binding.planItems, false)
            row.planCategory.text = plan.category.label(this@PlanActivity)
            row.planCategory.setBackgroundColor(ContextCompat.getColor(this, CategoryStyle.color(plan.category)))
            row.planName.text = DefaultExerciseGuides.displayName(this@PlanActivity, plan.exerciseName)
            row.planAmount.text = plan.amountText(this@PlanActivity)
            row.planDelete.contentDescription = getString(R.string.plan_delete_desc, DefaultExerciseGuides.displayName(this@PlanActivity, plan.exerciseName))
            row.planDelete.visibility = if (editable) View.VISIBLE else View.GONE
            row.planDelete.setOnClickListener { delete(plan) }
            binding.planItems.addView(row.root)
        }
        alarmOn = alarm != null
        if (alarm != null) {
            alarmHour = alarm.hour
            alarmMinute = alarm.minute
        }
        showAlarm()
    }

    private fun showAlarm() {
        binding.planAlarmSwitch.isChecked = alarmOn
        binding.planAlarmTime.text = ProfileSetupActivity.formatTime(alarmHour, alarmMinute)
        binding.planAlarmTime.isEnabled = alarmOn
        val time = ProfileSetupActivity.formatTime(alarmHour, alarmMinute)
        val day = shortDate(date)
        binding.planAlarmNote.text = when {
            !alarmOn -> getString(R.string.plan_alarm_off_note)
            planCount == 0 -> getString(R.string.plan_alarm_on_empty_note, day, time)
            else -> getString(R.string.plan_alarm_on_note, day, time)
        }
    }

    // ---------- 운동 넣기 · 빼기 ----------

    private fun pickExercise() {
        val owner = ownerId ?: return
        if (!editable) return
        lifecycleScope.launch {
            val exercises = withContext(AppDispatchers.io) {
                AppDatabase.getInstance(this@PlanActivity).exerciseDao().observeVisible(owner).first()
            }.sortedWith(compareBy<ExerciseEntity> { it.category.ordinal }.thenBy { it.name })
            if (exercises.isEmpty()) {
                Toast.makeText(this@PlanActivity, R.string.plan_no_exercises, Toast.LENGTH_SHORT).show()
                return@launch
            }
            AlertDialog.Builder(this@PlanActivity)
                .setTitle(R.string.plan_pick_title)
                .setItems(exercises.map { "${it.category.label(this@PlanActivity)} · ${DefaultExerciseGuides.displayName(this@PlanActivity, it.name)}" }.toTypedArray()) { _, which ->
                    askAmount(exercises[which])
                }
                .setNegativeButton(R.string.plan_cancel, null)
                .show()
        }
    }

    /** 세트 · 횟수 (유산소는 분). 값이 잘못되면 창을 닫지 않고 알려 준다 */
    private fun askAmount(exercise: ExerciseEntity) {
        val cardio = exercise.category == ExerciseCategory.CARDIO
        val form = DialogPlanAmountBinding.inflate(layoutInflater)
        form.planStrengthRow.visibility = if (cardio) View.GONE else View.VISIBLE
        form.planCardioRow.visibility = if (cardio) View.VISIBLE else View.GONE
        form.planSetsInput.setText(DEFAULT_SETS.toString())
        form.planRepsInput.setText(DEFAULT_REPS.toString())
        form.planMinutesInput.setText(DEFAULT_MINUTES.toString())
        val dialog = AlertDialog.Builder(this)
            .setTitle(getString(R.string.plan_amount_title, DefaultExerciseGuides.displayName(this, exercise.name)))
            .setView(form.root)
            .setPositiveButton(R.string.plan_add_ok, null)
            .setNegativeButton(R.string.plan_cancel, null)
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val plan = if (cardio) {
                    val minutes = readCount(form.planMinutesInput, WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES) ?: return@setOnClickListener
                    newPlan(exercise, sets = 1, reps = 0, minutes = minutes)
                } else {
                    val sets = readCount(form.planSetsInput, 1, MAX_SETS) ?: return@setOnClickListener
                    val reps = readCount(form.planRepsInput, 1, MAX_REPS) ?: return@setOnClickListener
                    newPlan(exercise, sets = sets, reps = reps, minutes = null)
                }
                dialog.dismiss()
                add(plan)
            }
        }
        dialog.show()
    }

    private fun newPlan(e: ExerciseEntity, sets: Int, reps: Int, minutes: Int?) = WorkoutPlanEntity(
        ownerId = ownerId!!, date = date, exerciseId = e.id, exerciseName = e.name, category = e.category,
        sets = sets, reps = reps, minutes = minutes, createdAt = System.currentTimeMillis(),
    )

    private fun readCount(input: EditText, min: Int, max: Int): Int? {
        val value = input.text.toString().trim().toIntOrNull()
        if (value == null || value !in min..max) {
            input.error = getString(R.string.exercise_count_error, min, max)
            input.requestFocus()
            return null
        }
        return value
    }

    private fun add(plan: WorkoutPlanEntity) {
        lifecycleScope.launch {
            withContext(AppDispatchers.io) { dao.insert(plan) }
            Toast.makeText(this@PlanActivity, getString(R.string.plan_added, DefaultExerciseGuides.displayName(this@PlanActivity, plan.exerciseName)), Toast.LENGTH_SHORT).show()
            PlanReminder.syncLater(this@PlanActivity) // 계획이 생겨서 알림이 울릴 수 있게 됨
        }
    }

    private fun delete(plan: WorkoutPlanEntity) {
        val owner = ownerId ?: return
        lifecycleScope.launch {
            withContext(AppDispatchers.io) { dao.delete(owner, plan.id) }
            PlanReminder.syncLater(this@PlanActivity) // 마지막 운동을 빼면 그날 알림은 울리지 않는다
        }
    }

    // ---------- 그날 알림 ----------

    private fun onAlarmSwitched(on: Boolean) {
        if (!on) {
            val owner = ownerId ?: return
            lifecycleScope.launch {
                withContext(AppDispatchers.io) { dao.deleteAlarm(owner, date) }
                PlanReminder.syncLater(this@PlanActivity)
            }
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
            return
        }
        saveAlarm(alarmHour, alarmMinute)
    }

    private fun pickTime() {
        TimePickerDialog(this, { _, hour, minute -> saveAlarm(hour, minute) }, alarmHour, alarmMinute, false).show()
    }

    private fun saveAlarm(hour: Int, minute: Int) {
        val owner = ownerId ?: return
        alarmHour = hour
        alarmMinute = minute
        lifecycleScope.launch {
            withContext(AppDispatchers.io) { dao.saveAlarm(PlanAlarmEntity(owner, date, hour, minute)) }
            PlanReminder.syncLater(this@PlanActivity)
        }
    }

    companion object {
        const val EXTRA_DATE = "plan_date"
        const val DEFAULT_SETS = 3
        const val DEFAULT_REPS = 10
        const val DEFAULT_MINUTES = 30
        const val MAX_SETS = WorkoutInputs.MAX_SETS
        const val MAX_REPS = WorkoutInputs.MAX_REPS

        fun newIntent(context: Context, date: String): Intent =
            Intent(context, PlanActivity::class.java).putExtra(EXTRA_DATE, date)

        /** "2026-12-10" → "12월 10일 (목)" / "Thu, Dec 10" (기기 언어) */
        fun dateLabel(date: String): String = DisplayDates.monthDayWeekday(date)

        /** "2026-12-10" → "12/10" */
        private fun shortDate(date: String) = "${date.substring(5, 7)}/${date.substring(8, 10)}"
    }
}
