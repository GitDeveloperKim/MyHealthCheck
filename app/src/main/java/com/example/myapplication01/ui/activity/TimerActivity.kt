package com.example.myapplication01.ui.activity

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.os.VibrationEffect
import android.os.Vibrator
import android.view.KeyEvent
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.widget.doAfterTextChanged
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.R
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.WorkoutRecorder
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.databinding.ActivityTimerBinding

/**
 * 운동 시간 / 휴식 시간 카운트다운 + 세트 카운트.
 * 운동 목록에서 [newIntent] 로 열면 운동 이름, 세트 진행 상황, [세트 완료] 버튼이 표시된다.
 * - 운동 시간(기본 2분)과 휴식 시간(기본 1분)은 화면의 입력 칸에서 설정한다.
 * - Start 를 누르면 운동 카운트다운이 시작되고, 시계 이미지가 시계방향으로 점점 녹색으로 물든다.
 *   운동 시간이 끝나면 진동/알림음 + 메시지로 알린다.
 * - [세트 완료] 는 운동 시간이 끝났거나, 세트 도중 Stop 으로 멈춘 상태에서 누를 수 있다.
 * - 마지막이 아닌 세트를 완료하면 휴식 카운트다운이 시작되고, 시계가 시계방향으로 점점 빨갛게 물든다.
 *   끝나면 진동/알림음 + 메시지로 알린다. 다음 세트는 Start 를 눌러 시작한다.
 * - 휴식 중에 Start 를 누르면 휴식을 끝내고 바로 다음 세트를 시작한다.
 * - 마지막 세트에서 [운동 완료] 를 누르면 운동 기록(workout_record)을 저장하고,
 *   완료 메시지를 띄운 뒤 운동 목록 화면으로 돌아간다. 도중에 나가면 기록하지 않는다.
 * - 왼쪽 위 뒤로가기 버튼을 누르면 바로 이전 화면(운동 목록)으로 돌아간다.
 * - 근력 운동은 안내 문구 아래 **무게(kg)** 칸: 이 운동의 지난 기록 무게로 채워 두고, 세트 시작 전에만 고칠 수 있다.
 *   넣으면 계획이 "3세트 × 10회 · 60kg" 로 바뀌고 기록에 저장한다 (비우면 맨몸).
 * - 유산소([cardioIntent]): 1세트, 운동 시간 = 정한 분, 휴식 없음. 일찍 끝내려면 Stop → [운동 완료] (실제로 한 시간만 기록).
 */
class TimerActivity : AppCompatActivity() {
    private lateinit var binding: ActivityTimerBinding

    var initTime = 0L // 종료버튼에 사용

    private enum class Phase {
        /** 세트 시작 전 (처음, 또는 휴식이 끝난 뒤) */
        READY,
        /** 운동 중 (카운트다운이 돌거나, Stop 으로 멈췄거나, 시간이 끝나서 [세트 완료] 대기) */
        EXERCISING,
        /** 세트 사이 휴식 중 */
        RESTING,
        /** 모든 세트 완료 */
        ALL_DONE,
    }

    // ---------- 세트 카운트 ----------
    /** 목표 세트 수. 0 이면 운동 정보 없이 열린 일반 운동 타이머 */
    private var totalSets = 0
    private var reps = 0
    /** 완료한 세트 수 */
    private var completedSets = 0
    /** 완료한 세트들의 실제 운동 시간 합계 */
    private var totalExerciseMs = 0L
    /** 실제로 쉰 시간 합계 (건너뛰기 · 휴식 중 Start 로 일찍 끝내면 그만큼만) */
    private var totalRestMs = 0L
    /** 첫 세트를 시작한 시각 (epoch ms). 0 = 아직 시작 전 */
    private var startedAtMs = 0L

    // ---------- 기록용 운동 정보 (운동 목록에서 넘어온 값) ----------
    private var exerciseName = ""
    private var exerciseId: Long? = null
    private var category: ExerciseCategory? = null
    /** 무게(kg). null = 맨몸 · 유산소. 세트를 시작할 때 무게 칸에서 읽는다 */
    private var weightKg: Double? = null
    /** 무게 칸을 쓰는지 (운동 목록에서 연 근력 운동) */
    private val usesWeight get() = hasExercise && !isCardio
    /** 운동 강도 MET (null 이면 부위 기본값) — 기록에 함께 저장 */
    private var met: Double? = null
    private val isCardio get() = category == ExerciseCategory.CARDIO

    // ---------- 카운트다운 (운동 / 휴식 공용) ----------
    private var phase = Phase.READY
    private var durationMs = 0L
    private var remainingMs = 0L
    /** 카운트다운이 돌고 있는지 (운동 중 Stop 하면 false) */
    private var isRunning = false
    /** 카운트다운이 끝나는 시각 (SystemClock.elapsedRealtime 기준) */
    private var endAtMs = 0L
    private val handler = Handler(Looper.getMainLooper())
    /** TICK_MS 마다 남은 시간을 다시 계산해 시계를 갱신하고, 0 이 되면 종료 처리 */
    private val tick = object : Runnable {
        override fun run() {
            remainingMs = (endAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
            if (remainingMs > 0L) {
                updateClock()
                handler.postDelayed(this, minOf(TICK_MS, remainingMs))
            } else {
                onCountdownFinished()
            }
        }
    }

    private val hasExercise get() = totalSets > 0
    /** 운동 중 Stop 으로 멈췄거나 운동 시간이 끝났을 때 세트를 완료할 수 있다 */
    private val canCompleteSet get() = hasExercise && phase == Phase.EXERCISING && !isRunning
    private val isExerciseTimeOver get() = phase == Phase.EXERCISING && remainingMs <= 0L

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityTimerBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // 운동 목록에서 넘어온 경우 운동 이름과 세트/횟수를 표시
        intent.getStringExtra(EXTRA_NAME)?.let { name ->
            totalSets = intent.getIntExtra(EXTRA_SETS, 0)
            reps = intent.getIntExtra(EXTRA_REPS, 0)
            exerciseName = name
            exerciseId = intent.getLongExtra(EXTRA_EXERCISE_ID, NO_ID).takeIf { it != NO_ID }
            category = intent.getStringExtra(EXTRA_CATEGORY)
                ?.let { runCatching { ExerciseCategory.valueOf(it) }.getOrNull() }
            weightKg = intent.getDoubleExtra(EXTRA_WEIGHT, NO_VALUE).takeIf { it > 0.0 }
            met = intent.getDoubleExtra(EXTRA_MET, NO_VALUE).takeIf { it > 0.0 }
            binding.exerciseName.text = DefaultExerciseGuides.displayName(this, name)
            showPlan()
            binding.exerciseName.visibility = View.VISIBLE
            binding.exercisePlan.visibility = View.VISIBLE
        }

        if (usesWeight) {
            binding.weightPanel.visibility = View.VISIBLE
            weightKg?.let { binding.weightInput.setText(WorkoutInputs.formatKg(it)) } ?: fillLastWeight()
            binding.weightInput.doAfterTextChanged {
                binding.weightInput.error = null
                showPlan()
            }
            showPlan()
        }

        if (hasExercise) {
            binding.setProgress.visibility = View.VISIBLE
            binding.setStatus.visibility = View.VISIBLE
            binding.setDoneButton.visibility = View.VISIBLE
        }

        // 유산소는 정한 분이 곧 운동 시간
        val cardioMinutes = intent.getIntExtra(EXTRA_MINUTES, 0)
        setDuration(
            binding.exerciseMinInput, binding.exerciseSecInput,
            if (isCardio && cardioMinutes > 0) cardioMinutes * 60_000L else DEFAULT_EXERCISE_MS,
        )
        setDuration(binding.restMinInput, binding.restSecInput, DEFAULT_REST_MS)

        binding.backButton.setOnClickListener { finish() }
        binding.startButton.setOnClickListener { start() }
        binding.stopButton.setOnClickListener { stop() }
        binding.resetButton.setOnClickListener { reset() }
        binding.setDoneButton.setOnClickListener { completeSet() }
        binding.restSkipButton.setOnClickListener { endRest(notify = false) }
        // 세트 시작 전에는 입력한 운동 시간을 시계에 미리 보여준다
        listOf(binding.exerciseMinInput, binding.exerciseSecInput).forEach {
            it.doAfterTextChanged { updateClock() }
        }

        updateViews()
    }

    override fun onDestroy() {
        cancelCountdown()
        super.onDestroy()
    }

    // ---------- Start / Stop / Reset ----------

    /** 세트 시작 전이면 새 세트 시작, 운동 중 멈춘 상태면 재개, 휴식 중이면 휴식을 끝내고 다음 세트 시작 */
    private fun start() {
        when (phase) {
            Phase.READY -> startExercise()
            Phase.RESTING -> {
                endRest(notify = false)
                startExercise()
            }
            Phase.EXERCISING -> if (!isRunning && remainingMs > 0L) runCountdown()
            Phase.ALL_DONE -> Unit
        }
        updateViews()
    }

    /** 운동 카운트다운 일시정지 */
    private fun stop() {
        if (phase != Phase.EXERCISING || !isRunning) return
        cancelCountdown()
        updateViews()
    }

    private fun reset() {
        cancelCountdown()
        isRunning = false
        phase = Phase.READY
        remainingMs = 0L
        completedSets = 0
        totalExerciseMs = 0L
        totalRestMs = 0L
        startedAtMs = 0L
        updateViews()
    }

    // ---------- 운동 ----------

    private fun startExercise() {
        if (usesWeight) {
            weightKg = when (val w = WorkoutInputs.readWeight(binding.weightInput.text.toString())) {
                WorkoutInputs.Weight.Bodyweight -> null
                is WorkoutInputs.Weight.Kg -> w.kg
                WorkoutInputs.Weight.Invalid -> {
                    binding.weightInput.error = getString(R.string.exercise_weight_error)
                    binding.weightInput.requestFocus()
                    return
                }
            }
        }
        val ms = readDuration(binding.exerciseMinInput, binding.exerciseSecInput, R.string.timer_exercise_label)
            ?: return
        if (startedAtMs == 0L) startedAtMs = System.currentTimeMillis()
        phase = Phase.EXERCISING
        durationMs = ms
        remainingMs = ms
        runCountdown()
    }

    private fun onExerciseTimeOver() {
        alert()
        if (hasExercise) {
            toast(if (isCardio) getString(R.string.timer_cardio_over) else getString(R.string.timer_exercise_over, completedSets + 1))
        } else {
            // 일반 타이머: 바로 다음 운동을 시작할 수 있게 처음 상태로
            toast(getString(R.string.timer_exercise_over_simple))
            phase = Phase.READY
        }
        updateViews()
    }

    // ---------- 세트 ----------

    /**
     * [세트 완료] 버튼: 완료 세트 +1.
     * 마지막 세트면 완료 메시지를 띄우고 운동 목록으로 돌아가고, 아니면 휴식 카운트다운을 시작한다.
     */
    private fun completeSet() {
        if (!canCompleteSet) return
        totalExerciseMs += durationMs - remainingMs
        completedSets++

        if (completedSets >= totalSets) {
            phase = Phase.ALL_DONE
            cancelCountdown()
            saveRecord()
            toast(allDoneText())
            // 타이머는 운동 목록에서 startActivity 로 열리므로 finish() 하면 목록 화면으로 돌아간다
            finish()
        } else {
            toast(getString(R.string.timer_set_done_toast, completedSets))
            startRest()
        }
    }

    /**
     * 운동 완료 기록 저장. 로그인 정보나 운동 부위를 모르면(운동 목록을 거치지 않은 경우) 저장하지 않는다.
     */
    private fun saveRecord() {
        val ownerId = OwnerId.current(this) ?: return
        val category = category ?: return
        val finishedAt = System.currentTimeMillis()
        val startedAt = startedAtMs.takeIf { it > 0L } ?: finishedAt
        WorkoutRecorder.save(
            this,
            WorkoutRecordEntity(
                ownerId = ownerId,
                exerciseId = exerciseId,
                exerciseName = exerciseName,
                category = category,
                date = RecordDates.of(startedAt),
                startedAt = startedAt,
                finishedAt = finishedAt,
                sets = completedSets,
                reps = reps,
                exerciseMs = totalExerciseMs,
                restMs = totalRestMs,
                weightKg = weightKg,
                met = met,
            ),
        )
    }

    // ---------- 휴식 ----------

    private fun startRest() {
        // 휴식 시간이 잘못 입력돼 있으면 기본값(1분)으로 쉰다
        val ms = readDuration(binding.restMinInput, binding.restSecInput, R.string.timer_rest_label)
            ?: DEFAULT_REST_MS.also { setDuration(binding.restMinInput, binding.restSecInput, it) }
        phase = Phase.RESTING
        durationMs = ms
        remainingMs = ms
        runCountdown()
        updateViews()
    }

    private fun endRest(notify: Boolean) {
        if (phase != Phase.RESTING) return
        cancelCountdown() // 멈춘 순간의 남은 시간이 remainingMs 에 기록된다
        totalRestMs += durationMs - remainingMs
        isRunning = false
        phase = Phase.READY
        if (notify) {
            alert()
            toast(getString(R.string.timer_rest_over, completedSets + 1))
        }
        updateViews()
    }

    // ---------- 카운트다운 ----------

    /** 남은 시간(remainingMs)부터 현재 단계(운동/휴식)의 카운트다운을 (재)시작 */
    private fun runCountdown() {
        handler.removeCallbacks(tick)
        isRunning = true
        endAtMs = SystemClock.elapsedRealtime() + remainingMs
        handler.postDelayed(tick, minOf(TICK_MS, remainingMs))
        updateClock()
    }

    /** 카운트다운을 멈춘다. 돌고 있었다면 멈춘 순간의 남은 시간을 정확히 기록한다 */
    private fun cancelCountdown() {
        handler.removeCallbacks(tick)
        if (isRunning) remainingMs = (endAtMs - SystemClock.elapsedRealtime()).coerceAtLeast(0L)
        isRunning = false
    }

    private fun onCountdownFinished() {
        remainingMs = 0L
        isRunning = false
        when (phase) {
            Phase.EXERCISING -> onExerciseTimeOver()
            Phase.RESTING -> endRest(notify = true)
            else -> Unit
        }
    }

    /** 종료 알림: 진동 + 짧은 알림음 */
    @Suppress("DEPRECATION")
    private fun alert() {
        (getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator)?.let { vibrator ->
            val pattern = longArrayOf(0, 300, 150, 300)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                vibrator.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                vibrator.vibrate(pattern, -1)
            }
        }
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 400)
            binding.root.postDelayed({ tone.release() }, 600L)
        } catch (e: RuntimeException) {
            // 오디오 장치를 쓸 수 없는 경우 진동만으로 알림
        }
    }

    // ---------- 시간 입력 ----------

    private fun setDuration(minInput: EditText, secInput: EditText, ms: Long) {
        val totalSec = ms / 1000L
        minInput.setText((totalSec / 60).toString())
        secInput.setText(String.format("%02d", totalSec % 60))
    }

    /** 분/초 입력 칸을 읽어 ms 로. 비어 있으면 0 으로 보고, 0초이거나 초가 59 를 넘으면 오류 메시지 후 null */
    private fun readDuration(minInput: EditText, secInput: EditText, labelRes: Int): Long? {
        val min = minInput.text.toString().toIntOrNull() ?: 0
        val sec = secInput.text.toString().toIntOrNull() ?: 0
        if (sec !in 0..59 || min !in 0..99 || min * 60 + sec <= 0) {
            toast(getString(R.string.timer_duration_error, getString(labelRes)))
            return null
        }
        return (min * 60L + sec) * 1000L
    }

    // ---------- 화면 갱신 ----------

    /**
     * 시계 갱신: 진행률만큼 문자판을 칠하고(운동 중 녹색, 휴식 중 빨강) 가운데에 시간을 겹쳐 표시한다.
     * - 운동/휴식 중: 남은 시간
     * - 세트 시작 전: 입력한 운동 시간 (잘못된 값이면 숨김)
     * - 모든 세트 완료: 숨김
     */
    private fun updateClock() {
        val clock = binding.alarmClock
        when (phase) {
            Phase.EXERCISING, Phase.RESTING -> {
                clock.fillColor = ContextCompat.getColor(
                    this,
                    if (phase == Phase.EXERCISING) R.color.exercise_clock_fill else R.color.rest_clock_fill
                )
                clock.progress = if (durationMs > 0L) 1f - remainingMs.toFloat() / durationMs else 0f
                clock.timeText = formatTime(remainingMs, roundUp = true)
            }
            Phase.READY -> {
                clock.progress = 0f
                clock.timeText = peekExerciseDuration()?.let { formatTime(it) }
            }
            Phase.ALL_DONE -> {
                clock.progress = 0f
                clock.timeText = null
            }
        }
    }

    /** 운동 시간 입력 칸의 값 (오류 메시지 없이). 잘못된 값이면 null */
    private fun peekExerciseDuration(): Long? {
        val min = binding.exerciseMinInput.text.toString().toIntOrNull() ?: 0
        val sec = binding.exerciseSecInput.text.toString().toIntOrNull() ?: 0
        if (sec !in 0..59 || min !in 0..99 || min * 60 + sec <= 0) return null
        return (min * 60L + sec) * 1000L
    }

    /** 버튼, 입력 칸, 세트 진행 표시, 휴식 패널, 시계를 현재 상태에 맞게 갱신 */
    private fun updateViews() {
        val paused = phase == Phase.EXERCISING && !isRunning && remainingMs > 0L
        binding.startButton.isEnabled = phase == Phase.READY || phase == Phase.RESTING || paused
        binding.stopButton.isEnabled = phase == Phase.EXERCISING && isRunning
        binding.resetButton.isEnabled = phase != Phase.READY || completedSets > 0

        // 시간 설정은 세트 시작 전에만 바꿀 수 있다
        val editable = phase == Phase.READY
        listOf(binding.exerciseMinInput, binding.exerciseSecInput, binding.restMinInput, binding.restSecInput, binding.weightInput)
            .forEach { it.isEnabled = editable }
        if (isCardio) {
            // 유산소는 휴식 설정이 필요 없다
            listOf(binding.restMinInput, binding.restSecInput).forEach { it.isEnabled = false }
        }

        // GONE 이 아니라 INVISIBLE: 자리를 유지해서 휴식에 들어갈 때 시계 그림 크기가 바뀌지 않게 한다
        binding.restPanel.visibility = when {
            phase == Phase.RESTING -> View.VISIBLE
            isCardio -> View.GONE // 유산소는 휴식이 없다 (1세트)
            hasExercise -> View.INVISIBLE
            else -> View.GONE // 일반 타이머는 휴식이 없으므로 자리도 필요 없음
        }
        updateClock()
        if (!hasExercise) return

        if (phase == Phase.ALL_DONE) {
            binding.setProgress.text = if (isCardio) getString(R.string.timer_cardio_progress) else getString(R.string.timer_set_progress, totalSets, totalSets)
            binding.setStatus.text = allDoneText()
            binding.setDoneButton.isEnabled = false
            binding.setDoneButton.setText(R.string.timer_set_last_done)
            return
        }

        val currentSet = completedSets + 1
        binding.setProgress.text = if (isCardio) getString(R.string.timer_cardio_progress) else getString(R.string.timer_set_progress, currentSet, totalSets)
        binding.setStatus.text = when {
            phase == Phase.RESTING -> getString(R.string.timer_rest_status, currentSet)
            isExerciseTimeOver -> getString(R.string.timer_exercise_finished_status)
            paused -> getString(R.string.timer_stopped_status)
            phase == Phase.EXERCISING && isCardio -> getString(R.string.timer_cardio_status)
            phase == Phase.EXERCISING -> getString(R.string.timer_set_status, reps)
            isCardio -> getString(R.string.timer_cardio_press_start)
            else -> getString(R.string.timer_press_start, currentSet)
        }
        binding.setDoneButton.isEnabled = canCompleteSet
        binding.setDoneButton.setText(
            if (currentSet == totalSets) R.string.timer_set_last_done else R.string.timer_set_done
        )
    }

    /** 운동 계획 한 줄: "3세트 × 10회", 무게 칸에 맞는 값이 있으면 "3세트 × 10회 · 60kg", 유산소 "유산소 30분" */
    private fun showPlan() {
        val weight = (WorkoutInputs.readWeight(binding.weightInput.text.toString()) as? WorkoutInputs.Weight.Kg)?.kg
            .takeIf { usesWeight }
        binding.exercisePlan.text = when {
            isCardio -> getString(R.string.exercise_plan_cardio, intent.getIntExtra(EXTRA_MINUTES, 0))
            weight != null -> getString(R.string.exercise_plan_weight, totalSets, reps, WorkoutInputs.formatKg(weight))
            else -> getString(R.string.exercise_plan, totalSets, reps)
        }
    }

    /** 무게 칸을 이 운동의 지난 기록 무게로 채운다 (지난번에 맨몸이었거나 기록이 없으면 비움) */
    private fun fillLastWeight() {
        val id = exerciseId ?: return
        val ownerId = OwnerId.current(this) ?: return
        lifecycleScope.launch {
            val last = withContext(AppDispatchers.io) {
                AppDatabase.getInstance(this@TimerActivity).workoutRecordDao().getByExercise(ownerId, id).firstOrNull()
            }
            // 그 사이 사용자가 이미 넣었거나 세트를 시작했으면 건드리지 않는다
            if (phase == Phase.READY && completedSets == 0 && binding.weightInput.text.isEmpty()) {
                last?.weightKg?.let { binding.weightInput.setText(WorkoutInputs.formatKg(it)) }
            }
        }
    }

    private fun allDoneText(): String =
        if (isCardio) getString(R.string.timer_cardio_done, formatTime(totalExerciseMs))
        else getString(R.string.timer_all_done, totalSets, formatTime(totalExerciseMs))

    /** mm:ss. [roundUp] 이면 올림 (카운트다운에서 0.2초 남아도 00:01 로 표시) */
    private fun formatTime(ms: Long, roundUp: Boolean = false): String {
        val totalSec = if (roundUp) (ms + 999L) / 1000L else ms / 1000L
        return String.format("%02d:%02d", totalSec / 60, totalSec % 60)
    }

    private fun toast(message: String) = Toast.makeText(this, message, Toast.LENGTH_SHORT).show()

    // 종료 버튼 만들기
    override fun onKeyDown(keyCode: Int, event: KeyEvent?): Boolean {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (System.currentTimeMillis() - initTime > 3000) {
                Toast.makeText(this, R.string.timer_press_again_to_exit, Toast.LENGTH_SHORT).show()
                initTime = System.currentTimeMillis()
                return true
            }
        }
        return super.onKeyDown(keyCode, event)
    }

    companion object {
        private const val EXTRA_NAME = "exercise_name"
        private const val EXTRA_SETS = "exercise_sets"
        private const val EXTRA_REPS = "exercise_reps"
        private const val EXTRA_EXERCISE_ID = "exercise_id"
        private const val EXTRA_CATEGORY = "exercise_category"
        private const val EXTRA_WEIGHT = "exercise_weight"
        private const val EXTRA_MET = "exercise_met"
        private const val EXTRA_MINUTES = "exercise_minutes"
        private const val NO_ID = -1L
        private const val NO_VALUE = -1.0

        private const val DEFAULT_EXERCISE_MS = 2 * 60_000L
        /** 세트 사이 휴식 기본값 — 홈 화면 위젯의 휴식 타이머도 이 값을 쓴다 */
        const val DEFAULT_REST_MS = 60_000L
        /** 시계가 부드럽게 물들도록 약 30fps 로 갱신 */
        private const val TICK_MS = 33L

        /** 운동 목록에서 타이머를 열 때 사용 */
        fun newIntent(
            context: Context,
            name: String,
            sets: Int,
            reps: Int,
            exerciseId: Long? = null,
            category: ExerciseCategory? = null,
            weightKg: Double? = null,
            met: Double? = null,
        ): Intent =
            Intent(context, TimerActivity::class.java)
                .putExtra(EXTRA_NAME, name)
                .putExtra(EXTRA_SETS, sets)
                .putExtra(EXTRA_REPS, reps)
                .putExtra(EXTRA_EXERCISE_ID, exerciseId ?: NO_ID)
                .putExtra(EXTRA_CATEGORY, category?.name)
                .putExtra(EXTRA_WEIGHT, weightKg ?: NO_VALUE)
                .putExtra(EXTRA_MET, met ?: NO_VALUE)

        /** 유산소: 1세트 · 정한 분 · 휴식 없음. 기록은 세트 1 · 횟수 0 */
        fun cardioIntent(context: Context, name: String, minutes: Int, exerciseId: Long? = null, met: Double? = null): Intent =
            newIntent(context, name, sets = 1, reps = 0, exerciseId = exerciseId, category = ExerciseCategory.CARDIO, met = met)
                .putExtra(EXTRA_MINUTES, minutes)
    }
}
