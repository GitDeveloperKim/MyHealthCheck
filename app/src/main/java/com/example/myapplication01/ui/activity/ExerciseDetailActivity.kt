package com.example.myapplication01.ui.activity

import com.example.myapplication01.vo.Sex
import com.example.myapplication01.data.profile.BodyProfiles
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.ui.exercise.WorkoutInputs
import kotlin.math.roundToInt
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.text.InputType
import android.view.LayoutInflater
import android.view.Menu
import android.view.MenuItem
import android.view.View
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.photo.ExercisePhotoStore
import com.example.myapplication01.databinding.ActivityExerciseDetailBinding
import com.example.myapplication01.databinding.ItemExerciseStepBinding
import com.example.myapplication01.ui.ExerciseImages
import com.example.myapplication01.ui.body.BodyRegions
import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.ui.exercise.ExerciseHistory
import com.example.myapplication01.ui.exercise.PersonalBest
import com.example.myapplication01.ui.exercise.VideoLinks
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 운동 설명 화면 (README 2차 기획 C-2). 운동 목록(입력하기 > Health)에서 운동을 누르면 열린다.
 * - 주요 부위: 프로필의 전신 앞 · 뒤 그림에 이 운동 부위만 강조
 * - 운동 방법: 기본 운동은 앱에 들어 있는 설명([DefaultExerciseGuides]), 내 운동은 직접 넣은 사진 · 설명(exercise_step)
 * - 주의할 점, 영상(내가 넣은 링크 또는 유튜브 검색), 내 기록
 * - 아래 세트 · 횟수 → 시작: 바로 타이머
 * - 내 운동은 오른쪽 위 [고치기] → 운동 고치기 화면
 */
class ExerciseDetailActivity : AppCompatActivity() {

    private lateinit var binding: ActivityExerciseDetailBinding
    private val exerciseId by lazy { intent.getLongExtra(EXTRA_EXERCISE_ID, -1L) }
    private var exercise: ExerciseEntity? = null

    /** 화면에 보이는 단계 수 (테스트 · 확인용) */
    var shownStepCount = 0
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExerciseDetailBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setTitle(R.string.detail_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        binding.targetBack.side = BodyRegions.Side.BACK

        binding.watchVideoButton.setOnClickListener { exercise?.let { openUrl(VideoLinks.urlToOpen(searchQuery(it.name), it.videoUrl)) } }
        binding.searchVideoButton.setOnClickListener { exercise?.let { openUrl(VideoLinks.searchUrl(searchQuery(it.name))) } }
        binding.editLinkButton.setOnClickListener { exercise?.let { showLinkDialog(it) } }
        binding.startButton.setOnClickListener { start() }
    }

    /** 고치기 화면에서 돌아오면 바뀐 내용을 다시 보여 준다 */
    override fun onResume() {
        super.onResume()
        load()
    }

    override fun onCreateOptionsMenu(menu: Menu): Boolean {
        menu.add(Menu.NONE, MENU_EDIT, Menu.NONE, R.string.detail_edit)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        menu.add(Menu.NONE, MENU_DELETE, Menu.NONE, R.string.detail_delete)
            .setShowAsAction(MenuItem.SHOW_AS_ACTION_ALWAYS)
        return true
    }

    /** [고치기] · [삭제] 는 내 운동에만 */
    override fun onPrepareOptionsMenu(menu: Menu): Boolean {
        val mine = exercise?.ownerId != null
        menu.findItem(MENU_EDIT)?.isVisible = mine
        menu.findItem(MENU_DELETE)?.isVisible = mine
        return super.onPrepareOptionsMenu(menu)
    }

    /**
     * 내 운동 지우기: 확인 창 → 목록에서 숨김(행은 남겨 지난 기록과의 연결 유지) → 안내 후 운동 목록으로.
     */
    private fun confirmDelete() {
        val e = exercise?.takeIf { it.ownerId != null } ?: return
        AlertDialog.Builder(this)
            .setTitle(getString(R.string.exercise_delete_title, e.name))
            .setMessage(R.string.exercise_delete_message)
            .setPositiveButton(R.string.exercise_delete_confirm) { _, _ ->
                lifecycleScope.launch {
                    withContext(AppDispatchers.io) { AppDatabase.getInstance(this@ExerciseDetailActivity).exerciseDao().markDeleted(e.id) }
                    Toast.makeText(this@ExerciseDetailActivity, getString(R.string.detail_deleted, e.name), Toast.LENGTH_SHORT).show()
                    finish()
                }
            }
            .setNegativeButton(R.string.exercise_delete_cancel, null)
            .show()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean = when (item.itemId) {
        android.R.id.home -> { finish(); true }
        MENU_EDIT -> { startActivity(ExerciseEditActivity.editIntent(this, exerciseId)); true }
        MENU_DELETE -> { confirmDelete(); true }
        else -> super.onOptionsItemSelected(item)
    }

    private fun load() {
        val ownerId = OwnerId.current(this)
        lifecycleScope.launch {
            val loaded = withContext(AppDispatchers.io) {
                val db = AppDatabase.getInstance(this@ExerciseDetailActivity)
                val entity = db.exerciseDao().getById(exerciseId) ?: return@withContext null
                // 다른 계정의 운동은 보여 주지 않는다
                if (entity.ownerId != null && entity.ownerId != ownerId) return@withContext null
                val steps = if (entity.ownerId == null) {
                    DefaultExerciseGuides.forName(this@ExerciseDetailActivity, entity.name)?.steps.orEmpty().map { ShownStep(it.text, it.imageRes, null) }
                } else {
                    val photos = ExercisePhotoStore.get(this@ExerciseDetailActivity)
                    db.exerciseStepDao().getSteps(entity.id).map { ShownStep(it.description, null, it.photoPath?.let(photos::load)) }
                }
                val records = ownerId?.let { db.workoutRecordDao().getByExercise(it, entity.id) }.orEmpty()
                // "내 기록": 마지막 · 지금까지 · 최근, 다음 줄에 최고 기록
                val history = ownerId?.let { ExerciseHistory.summary(this@ExerciseDetailActivity, records, AppClock.today()) }
                    ?.let { listOfNotNull(it, PersonalBest.summary(this@ExerciseDetailActivity, records)).joinToString("\n") }
                Loaded(entity, steps, history, records.firstOrNull(), BodyProfiles.get(this@ExerciseDetailActivity)?.sex)
            }
            if (loaded == null) {
                Toast.makeText(this@ExerciseDetailActivity, R.string.detail_not_found, Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            show(loaded)
        }
    }

    private class ShownStep(val text: String, val imageRes: Int?, val photo: Bitmap?)
    private class Loaded(
        val exercise: ExerciseEntity,
        val steps: List<ShownStep>,
        val history: String?,
        val latest: WorkoutRecordEntity?,
        val sex: Sex?,
    )

    /** 입력칸을 지난 기록으로 한 번만 채운다 (다시 불러올 때 사용자가 고친 값을 덮지 않게) */
    private var inputsFilled = false

    private fun show(loaded: Loaded) {
        val e = loaded.exercise
        exercise = e
        invalidateOptionsMenu()

        binding.exerciseIcon.setImageResource(ExerciseImages.resolve(e.imageResName))
        binding.exerciseName.text = DefaultExerciseGuides.displayName(this@ExerciseDetailActivity, e.name)
        binding.exerciseSubtitle.text = listOf(e.category.label(this@ExerciseDetailActivity), DefaultExerciseGuides.displayDescription(this@ExerciseDetailActivity, e)).filter { it.isNotBlank() }.joinToString(" · ")
        binding.customBadge.visibility = if (e.ownerId != null) View.VISIBLE else View.GONE

        // 근력: 세트 · 횟수 (무게는 타이머 화면에서) / 유산소: 분. 처음 열 때 지난번 분으로 채운다
        val cardio = e.category == ExerciseCategory.CARDIO
        binding.strengthInputs.visibility = if (cardio) View.GONE else View.VISIBLE
        binding.cardioInputs.visibility = if (cardio) View.VISIBLE else View.GONE
        if (!inputsFilled) {
            inputsFilled = true
            loaded.latest?.takeIf { cardio }?.let { last ->
                binding.minutesInput.setText(
                    (last.exerciseMs / 60_000.0).roundToInt().coerceIn(WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES).toString()
                )
            }
        }

        // 주요 부위: 프로필과 같은 성별 그림, 이 운동 부위만 강조 (유산소는 몸 부위가 아니라 숨김)
        binding.targetTitle.visibility = if (cardio) View.GONE else View.VISIBLE
        binding.targetRow.visibility = if (cardio) View.GONE else View.VISIBLE
        listOf(binding.targetFront, binding.targetBack).forEach {
            it.sex = loaded.sex
            it.highlight = setOf(e.category)
        }

        // 운동 방법
        binding.stepsContainer.removeAllViews()
        loaded.steps.forEachIndexed { index, step ->
            val item = ItemExerciseStepBinding.inflate(LayoutInflater.from(this), binding.stepsContainer, false)
            item.stepNumber.text = (index + 1).toString()
            item.stepText.text = step.text
            when {
                step.photo != null -> { item.stepImage.setImageBitmap(step.photo); item.stepImage.visibility = View.VISIBLE }
                step.imageRes != null -> { item.stepImage.setImageResource(step.imageRes); item.stepImage.visibility = View.VISIBLE }
                else -> item.stepImage.visibility = View.GONE
            }
            item.stepImage.contentDescription = getString(R.string.detail_step_image, index + 1)
            binding.stepsContainer.addView(item.root)
        }
        shownStepCount = loaded.steps.size
        binding.noStepsText.visibility = if (loaded.steps.isEmpty()) View.VISIBLE else View.GONE
        binding.noStepsText.setText(if (e.ownerId != null) R.string.detail_no_steps_custom else R.string.detail_no_steps)

        // 주의할 점: 기본 운동은 앱 설명, 내 운동은 직접 넣은 글 (줄마다 하나)
        val cautions = if (e.ownerId == null) {
            DefaultExerciseGuides.forName(this, e.name)?.cautions.orEmpty()
        } else {
            e.caution.orEmpty().lines().map { it.trim().removePrefix("•").trim() }.filter { it.isNotEmpty() }
        }
        binding.cautionTitle.visibility = if (cautions.isEmpty()) View.GONE else View.VISIBLE
        binding.cautionText.visibility = binding.cautionTitle.visibility
        binding.cautionText.text = cautions.joinToString("\n") { "• $it" }

        // 영상
        binding.videoLinkText.text = when (val link = VideoLinks.normalize(e.videoUrl)) {
            is VideoLinks.Result.Valid -> getString(R.string.detail_video_saved, link.url)
            else -> getString(R.string.detail_video_search, searchQuery(e.name))
        }

        binding.historyText.text = loaded.history ?: getString(R.string.detail_no_history)
    }

    /** 영상 링크 바꾸기: 저장(주소 확인) · 지우기(검색 링크로) · 취소. 기본 운동도 바꿀 수 있다 */
    private fun showLinkDialog(e: ExerciseEntity) {
        val input = EditText(this).apply {
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            hint = getString(R.string.detail_link_hint)
            setText(e.videoUrl.orEmpty())
            id = R.id.videoLinkInput
        }
        AlertDialog.Builder(this)
            .setTitle(R.string.detail_link_title)
            .setMessage(R.string.detail_link_message)
            .setView(input)
            .setPositiveButton(R.string.detail_link_save) { _, _ ->
                when (val result = VideoLinks.normalize(input.text.toString())) {
                    is VideoLinks.Result.Valid -> saveLink(e, result.url)
                    VideoLinks.Result.Empty -> saveLink(e, null)
                    VideoLinks.Result.Invalid ->
                        Toast.makeText(this, R.string.detail_link_invalid, Toast.LENGTH_LONG).show()
                }
            }
            .setNeutralButton(R.string.detail_link_clear) { _, _ -> saveLink(e, null) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    private fun saveLink(e: ExerciseEntity, url: String?) {
        lifecycleScope.launch {
            withContext(AppDispatchers.io) { AppDatabase.getInstance(this@ExerciseDetailActivity).exerciseDao().setVideoUrl(e.id, url) }
            Toast.makeText(
                this@ExerciseDetailActivity,
                if (url == null) R.string.detail_link_cleared else R.string.detail_link_saved,
                Toast.LENGTH_SHORT,
            ).show()
            load()
        }
    }

    /** 유튜브 검색어: "벤치프레스 운동 자세" */
    private fun searchQuery(name: String) = getString(R.string.video_search_query, DefaultExerciseGuides.displayName(this, name))

    private fun openUrl(url: String) {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, R.string.detail_no_browser, Toast.LENGTH_SHORT).show()
        }
    }

    /** 근력은 세트 · 횟수(무게는 타이머 화면에서), 유산소는 분을 확인하고 타이머로 (운동 목록의 [시작]과 같은 범위) */
    private fun start() {
        val e = exercise ?: return
        if (e.category == ExerciseCategory.CARDIO) {
            val minutes = readCount(binding.minutesInput, WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES) ?: return
            startActivity(TimerActivity.cardioIntent(this, e.name, minutes, e.id, e.met))
            return
        }
        val sets = readCount(binding.setsInput, 1, 99) ?: return
        val reps = readCount(binding.repsInput, 1, 999) ?: return
        startActivity(TimerActivity.newIntent(this, e.name, sets, reps, e.id, e.category, met = e.met))
    }

    private fun readCount(input: EditText, min: Int, max: Int): Int? {
        val value = input.text.toString().trim().toIntOrNull()
        if (value == null || value !in min..max) {
            input.error = getString(R.string.exercise_count_error, min, max)
            input.requestFocus()
            return null
        }
        return value
    }

    companion object {
        private const val EXTRA_EXERCISE_ID = "exercise_id"
        private const val MENU_EDIT = 1
        private const val MENU_DELETE = 2

        fun newIntent(context: Context, exerciseId: Long): Intent =
            Intent(context, ExerciseDetailActivity::class.java).putExtra(EXTRA_EXERCISE_ID, exerciseId)
    }
}
