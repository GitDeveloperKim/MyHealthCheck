package com.example.myapplication01.widget

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.InputType
import android.widget.EditText
import android.widget.FrameLayout
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 위젯에서 여는 작은 창 (뒤에 홈 화면이 그대로 보임).
 * - [MODE_EXERCISE]: 운동 이름을 눌렀을 때 — 운동 목록에서 고르기 (타이머 중이면 바로 닫힘)
 * - [MODE_WEIGHT]: 무게 값을 눌렀을 때 — 무게 직접 넣기 (비우면 맨몸)
 */
class QuickLogPickerActivity : AppCompatActivity() {

    private var widgetId = AppWidgetManager.INVALID_APPWIDGET_ID

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        widgetId = intent.getIntExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, AppWidgetManager.INVALID_APPWIDGET_ID)
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        // 화면을 돌려 다시 만들어져도 창을 다시 띄운다 (창은 Activity 와 함께 닫히므로)
        when (intent.getStringExtra(EXTRA_MODE)) {
            MODE_EXERCISE -> showExercises()
            MODE_WEIGHT -> showWeight()
            else -> finish()
        }
    }

    private fun showExercises() {
        if (!QuickLogWidget.canChooseExercise(this, widgetId)) {
            finish()
            return
        }
        val owner = OwnerId.current(this) ?: return finish()
        lifecycleScope.launch {
            val exercises = withContext(AppDispatchers.io) { AppDatabase.getInstance(this@QuickLogPickerActivity).exerciseDao().getVisible(owner) }
            if (exercises.isEmpty()) {
                finish()
                return@launch
            }
            val selectedId = QuickLogWidget.currentState(this@QuickLogPickerActivity, widgetId).exerciseId
            val labels = exercises.map { getString(R.string.widget_exercise_title, DefaultExerciseGuides.displayName(this@QuickLogPickerActivity, it.name), getString(QuickLogWidget.categoryLabel(it.category))) }
            AlertDialog.Builder(this@QuickLogPickerActivity)
                .setTitle(R.string.widget_pick_exercise)
                .setSingleChoiceItems(labels.toTypedArray(), exercises.indexOfFirst { it.id == selectedId }) { dialog, which ->
                    val chosen = exercises[which].id
                    dialog.dismiss()
                    applyAndFinish { QuickLogWidget.selectExercise(applicationContext, widgetId, chosen) }
                }
                .setNegativeButton(R.string.widget_cancel_dialog, null)
                .setOnDismissListener { if (!isChangingConfigurations && !applying) finish() }
                .show()
        }
    }

    private fun showWeight() {
        if (OwnerId.current(this) == null) return finish()
        val current = QuickLogWidget.currentState(this, widgetId).weightKg
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL
            hint = getString(R.string.widget_weight_dialog_hint)
            current?.let { setText(WorkoutInputs.formatKg(it)); selectAll() }
        }
        val padding = (20 * resources.displayMetrics.density).toInt()
        val box = FrameLayout(this).apply {
            setPadding(padding, padding / 2, padding, 0)
            addView(input)
        }
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.widget_weight_dialog_title)
            .setView(box)
            .setPositiveButton(R.string.widget_ok, null)
            .setNegativeButton(R.string.widget_cancel_dialog, null)
            .setOnDismissListener { if (!isChangingConfigurations && !applying) finish() }
            .create()
        dialog.setOnShowListener {
            // 잘못된 값이면 창을 닫지 않고 칸에 오류
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                when (val w = WorkoutInputs.readWeight(input.text.toString())) {
                    WorkoutInputs.Weight.Invalid -> input.error = getString(R.string.exercise_weight_error)
                    else -> {
                        val kg = (w as? WorkoutInputs.Weight.Kg)?.kg
                        dialog.dismiss()
                        applyAndFinish { QuickLogWidget.setWeight(applicationContext, widgetId, kg) }
                    }
                }
            }
        }
        dialog.show()
        input.requestFocus()
        dialog.window?.setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_VISIBLE)
    }

    /** 고른 값을 위젯에 넣는 중 (창이 닫혀도 저장이 끝날 때까지 기다렸다가 닫는다) */
    private var applying = false

    private fun applyAndFinish(block: suspend () -> Unit) {
        applying = true
        lifecycleScope.launch {
            withContext(AppDispatchers.io) { block() }
            finish()
        }
    }

    companion object {
        const val MODE_EXERCISE = "exercise"
        const val MODE_WEIGHT = "weight"
        private const val EXTRA_MODE = "mode"

        fun intent(context: Context, widgetId: Int, mode: String): Intent =
            Intent(context, QuickLogPickerActivity::class.java)
                .putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId)
                .putExtra(EXTRA_MODE, mode)
                // 위젯 id · 창 종류마다 다른 Intent 로 보이게 (PendingIntent 가 서로 덮어쓰지 않게)
                .setData(android.net.Uri.parse("quicklog://$widgetId/$mode"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    }
}
