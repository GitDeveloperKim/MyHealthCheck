package com.example.myapplication01.ui.activity

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.ui.exercise.WorkoutInputs
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.MenuItem
import android.view.View
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.db.ExerciseStepEntity
import com.example.myapplication01.data.photo.ExercisePhotoStore
import com.example.myapplication01.data.photo.PhotoImages
import com.example.myapplication01.databinding.ActivityExerciseEditBinding
import com.example.myapplication01.databinding.ItemEditStepBinding
import com.example.myapplication01.ui.CategoryStyle
import com.example.myapplication01.ui.ExerciseImages
import com.example.myapplication01.ui.exercise.VideoLinks
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.IOException

/**
 * 운동 직접 추가 (README 기획안 9장 8단계) · 내 운동 고치기 (2차 기획 C-2).
 * - 이름 · 부위 · 설명 → 이 사용자만 보는 운동으로 exercise 테이블에 저장. 그림은 고른 부위의 기본 그림.
 * - 운동 방법(선택): 사진 최대 3장 + 사진마다 설명. 사진은 기기 안에 암호화 저장([ExercisePhotoStore]).
 * - 주의할 점(선택, 줄마다 하나), 운동 영상 링크(선택, http/https — 비우면 유튜브 검색).
 * - 부위에 "유산소"도 고를 수 있다 (세트 · 횟수 대신 분으로 운동).
 * - 운동 강도 MET(선택): 걷기 3.5 · 근력 5 · 달리기 8 같은 비교 표를 보고 넣는다. 비우면 부위 기본값 (kcal 계산에 쓰임).
 * - [editIntent] 로 열면 저장된 내 운동을 채워서 보여 주고, 저장하면 고친다.
 */
class ExerciseEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityExerciseEditBinding
    private val editId: Long? by lazy { intent.getLongExtra(EXTRA_EXERCISE_ID, -1L).takeIf { it > 0 } }
    private val isEditMode get() = editId != null

    private val categoryButtons by lazy {
        mapOf(
            R.id.categoryChest to ExerciseCategory.CHEST,
            R.id.categoryBack to ExerciseCategory.BACK,
            R.id.categoryLeg to ExerciseCategory.LEG,
            R.id.categoryArm to ExerciseCategory.ARM,
            R.id.categoryAbs to ExerciseCategory.ABS,
            R.id.categoryCardio to ExerciseCategory.CARDIO,
        )
    }

    private val selectedCategory: ExerciseCategory?
        get() = categoryButtons[binding.categoryGroup.checkedRadioButtonId]

    /** 단계별 사진 상태: 저장돼 있던 사진 · 새로 고른 사진 · 뺀 사진 */
    @VisibleForTesting
    class StepPhoto(var savedPath: String? = null, var newUri: Uri? = null, var removed: Boolean = false) {
        val hasPhoto get() = newUri != null || (savedPath != null && !removed)
    }

    @VisibleForTesting
    val stepPhotos = List(ExercisePhotoStore.MAX_STEPS) { StepPhoto() }
    private val stepViews by lazy { listOf(binding.step1, binding.step2, binding.step3) }

    /** 사진 고르기를 누른 단계 (0부터) */
    private var pickingStep = -1

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && pickingStep in stepPhotos.indices) onStepPhotoPicked(pickingStep, uri)
        pickingStep = -1
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExerciseEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setTitle(if (isEditMode) R.string.exercise_edit_title else R.string.exercise_add_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)
        if (isEditMode) binding.saveButton.setText(R.string.exercise_edit_save)

        stepViews.forEachIndexed { index, step ->
            step.stepLabel.text = getString(R.string.exercise_step_label, index + 1)
            step.stepPhoto.contentDescription = getString(R.string.exercise_step_pick_photo, index + 1)
            step.stepPhoto.setOnClickListener { askPhoto(index) }
            step.removePhoto.setOnClickListener { removeStepPhoto(index) }
        }

        binding.categoryGroup.setOnCheckedChangeListener { _, _ -> updatePreview() }
        binding.saveButton.setOnClickListener { save() }
        updatePreview()

        if (savedInstanceState != null) {
            restoreState(savedInstanceState)
        } else {
            editId?.let { loadForEdit(it) }
        }
        refreshStepPhotos()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putInt(STATE_PICKING, pickingStep)
        stepPhotos.forEachIndexed { i, p ->
            outState.putString("$STATE_SAVED$i", p.savedPath)
            outState.putParcelable("$STATE_NEW$i", p.newUri)
            outState.putBoolean("$STATE_REMOVED$i", p.removed)
        }
    }

    @Suppress("DEPRECATION")
    private fun restoreState(state: Bundle) {
        pickingStep = state.getInt(STATE_PICKING, -1)
        stepPhotos.forEachIndexed { i, p ->
            p.savedPath = state.getString("$STATE_SAVED$i")
            p.newUri = state.getParcelable("$STATE_NEW$i")
            p.removed = state.getBoolean("$STATE_REMOVED$i")
        }
    }

    private fun updatePreview() {
        val category = selectedCategory
        if (category == null) {
            binding.previewImage.setImageResource(R.drawable.ic_muscles)
            binding.previewImage.alpha = 0.3f
            binding.previewText.setText(R.string.exercise_add_preview_hint)
        } else {
            binding.previewImage.setImageResource(CategoryStyle.icon(category))
            binding.previewImage.alpha = 1f
            binding.previewText.text = getString(R.string.exercise_add_preview, category.label(this@ExerciseEditActivity))
        }
        // MET 을 비우면 쓰일 값 (부위 기본값)
        binding.metInput.hint = getString(
            R.string.exercise_add_met_hint,
            WorkoutInputs.formatKg(EnergyCalculator.defaultMet(category ?: ExerciseCategory.CHEST)),
        )
    }

    // ---------- 고치기: 저장된 내 운동 채우기 ----------

    private fun loadForEdit(id: Long) {
        val ownerId = OwnerId.current(this)
        lifecycleScope.launch {
            val loaded = withContext(AppDispatchers.io) {
                val db = AppDatabase.getInstance(this@ExerciseEditActivity)
                val e = db.exerciseDao().getById(id)?.takeIf { it.ownerId != null && it.ownerId == ownerId && !it.isDeleted }
                e?.let { it to db.exerciseStepDao().getSteps(id) }
            }
            if (loaded == null) {
                Toast.makeText(this@ExerciseEditActivity, R.string.detail_not_found, Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            val (e, steps) = loaded
            binding.nameInput.setText(e.name)
            categoryButtons.entries.firstOrNull { it.value == e.category }?.let { binding.categoryGroup.check(it.key) }
            binding.descriptionInput.setText(e.description)
            binding.metInput.setText(e.met?.let(WorkoutInputs::formatKg).orEmpty())
            binding.cautionInput.setText(e.caution.orEmpty())
            binding.videoInput.setText(e.videoUrl.orEmpty())
            steps.filter { it.stepNo in 1..ExercisePhotoStore.MAX_STEPS }.forEach { step ->
                stepViews[step.stepNo - 1].stepDescription.setText(step.description)
                stepPhotos[step.stepNo - 1].savedPath = step.photoPath
            }
            refreshStepPhotos()
        }
    }

    // ---------- 단계 사진 ----------

    private fun askPhoto(index: Int) {
        pickingStep = index
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    /** 사진 선택기에서 고른 사진 (저장은 [저장] 버튼을 누를 때) */
    @VisibleForTesting
    fun onStepPhotoPicked(index: Int, uri: Uri) {
        stepPhotos[index].newUri = uri
        stepPhotos[index].removed = false
        refreshStepPhotos()
    }

    private fun removeStepPhoto(index: Int) {
        stepPhotos[index].newUri = null
        stepPhotos[index].removed = true
        refreshStepPhotos()
    }

    /** 단계 칸의 사진 미리보기 다시 그리기 */
    private fun refreshStepPhotos() {
        stepPhotos.forEachIndexed { index, p ->
            val view = stepViews[index]
            view.removePhoto.visibility = if (p.hasPhoto) View.VISIBLE else View.GONE
            if (!p.hasPhoto) {
                showPlaceholder(view)
                return@forEachIndexed
            }
            lifecycleScope.launch {
                val bitmap = withContext(AppDispatchers.io) { loadThumbnail(p) }
                if (bitmap != null) {
                    view.stepPhoto.setPadding(0, 0, 0, 0)
                    view.stepPhoto.scaleType = android.widget.ImageView.ScaleType.CENTER_CROP
                    view.stepPhoto.setImageBitmap(bitmap)
                } else {
                    showPlaceholder(view)
                }
            }
        }
    }

    private fun showPlaceholder(view: ItemEditStepBinding) {
        val pad = (22 * resources.displayMetrics.density).toInt()
        view.stepPhoto.setPadding(pad, pad, pad, pad)
        view.stepPhoto.scaleType = android.widget.ImageView.ScaleType.CENTER_INSIDE
        view.stepPhoto.setImageResource(R.drawable.ic_add_photo_24)
    }

    private fun loadThumbnail(p: StepPhoto): Bitmap? = try {
        p.newUri?.let { PhotoImages.decodeForStorage(contentResolver, it, THUMBNAIL_SIDE) }
            ?: p.savedPath?.takeIf { !p.removed }?.let { ExercisePhotoStore.get(this).load(it) }
    } catch (e: IOException) {
        null
    } catch (e: SecurityException) {
        null
    }

    // ---------- 저장 ----------

    /** 입력을 확인하고 저장. 잘못된 입력이면 해당 칸에 오류를 표시하고 저장하지 않는다 */
    private fun save() {
        val name = binding.nameInput.text.toString().trim()
        val description = binding.descriptionInput.text.toString().trim()
        val caution = binding.cautionInput.text.toString().trim().ifEmpty { null }
        val category = selectedCategory

        if (name.isEmpty()) {
            binding.nameInput.error = getString(R.string.exercise_add_error_name)
            binding.nameInput.requestFocus()
            return
        }
        if (name.length > MAX_NAME) {
            binding.nameInput.error = getString(R.string.exercise_add_error_name_length, MAX_NAME)
            return
        }
        if (category == null) {
            Toast.makeText(this, R.string.exercise_add_error_category, Toast.LENGTH_SHORT).show()
            return
        }
        val metText = binding.metInput.text.toString().trim().replace(',', '.')
        val met = if (metText.isEmpty()) null else metText.toDoubleOrNull()?.takeIf { it in MIN_MET..MAX_MET }
        if (metText.isNotEmpty() && met == null) {
            binding.metInput.error = getString(R.string.exercise_add_met_error)
            binding.metInput.requestFocus()
            return
        }
        val videoUrl = when (val link = VideoLinks.normalize(binding.videoInput.text.toString())) {
            is VideoLinks.Result.Valid -> link.url
            VideoLinks.Result.Empty -> null
            VideoLinks.Result.Invalid -> {
                binding.videoInput.error = getString(R.string.detail_link_invalid)
                binding.videoInput.requestFocus()
                return
            }
        }
        val ownerId = OwnerId.current(this)
        if (ownerId == null) {
            Toast.makeText(this, R.string.exercise_add_error_login, Toast.LENGTH_SHORT).show()
            return
        }
        val stepTexts = stepViews.map { it.stepDescription.text.toString().trim() }

        binding.saveButton.isEnabled = false
        lifecycleScope.launch {
            val result = withContext(AppDispatchers.io) {
                val db = AppDatabase.getInstance(this@ExerciseEditActivity)
                val dao = db.exerciseDao()
                // 기본 운동 + 내가 추가한 운동 중 같은 이름(대소문자 · 띄어쓰기 무시)이 있으면 저장하지 않는다 (고치는 운동 자신은 제외).
                // 기본 운동은 화면에 보이는 이름(영어 "Bench press")도 같은 이름으로 본다
                val key = normalize(name)
                val context = this@ExerciseEditActivity
                if (dao.observeVisible(ownerId).first().any {
                        it.id != editId && (normalize(it.name) == key || normalize(DefaultExerciseGuides.displayName(context, it.name)) == key)
                    }
                ) {
                    return@withContext SaveResult.DUPLICATE
                }
                val values = ExerciseEntity(
                    ownerId = ownerId,
                    name = name,
                    category = category,
                    description = description.ifEmpty { getString(R.string.exercise_add_default_description, category.label(this@ExerciseEditActivity)) },
                    imageResName = ExerciseImages.defaultNameFor(category),
                    caution = caution,
                    videoUrl = videoUrl,
                    met = met?.let { Math.round(it * 10) / 10.0 },
                )
                val id = editId?.let { existing ->
                    val old = dao.getById(existing) ?: return@withContext SaveResult.DUPLICATE
                    dao.update(values.copy(id = existing, createdAt = old.createdAt))
                    existing
                } ?: dao.insert(values)

                val photoFailed = saveSteps(db, ownerId, id, stepTexts)
                if (photoFailed) SaveResult.SAVED_PHOTO_FAILED else SaveResult.SAVED
            }
            when (result) {
                SaveResult.DUPLICATE -> {
                    binding.saveButton.isEnabled = true
                    binding.nameInput.error = getString(R.string.exercise_add_error_duplicate)
                    binding.nameInput.requestFocus()
                }
                else -> {
                    if (result == SaveResult.SAVED_PHOTO_FAILED) {
                        Toast.makeText(this@ExerciseEditActivity, R.string.exercise_step_photo_failed, Toast.LENGTH_LONG).show()
                    } else {
                        val done = if (isEditMode) R.string.exercise_edit_done else R.string.exercise_add_done
                        Toast.makeText(this@ExerciseEditActivity, getString(done, name), Toast.LENGTH_SHORT).show()
                    }
                    finish()
                }
            }
        }
    }

    private enum class SaveResult { SAVED, SAVED_PHOTO_FAILED, DUPLICATE }

    /**
     * 운동 방법 단계 저장. 사진도 설명도 없는 단계는 저장하지 않는다.
     * @return 새로 고른 사진 중 저장하지 못한 것이 있으면 true
     */
    private suspend fun saveSteps(db: AppDatabase, ownerId: String, exerciseId: Long, texts: List<String>): Boolean {
        val photos = ExercisePhotoStore.get(this)
        var failed = false
        val steps = stepPhotos.mapIndexedNotNull { index, p ->
            val stepNo = index + 1
            val path = when {
                // 새 사진 저장에 실패하면 예전 사진을 그대로 둔다
                p.newUri != null -> photos.saveFromUri(contentResolver, p.newUri!!, ownerId, exerciseId, stepNo)
                    ?: p.savedPath.takeIf { !p.removed }.also { failed = true }
                p.removed -> null
                else -> p.savedPath
            }
            if (path == null) p.savedPath?.let(photos::delete) // 뺀 사진의 예전 파일 정리
            val text = texts[index]
            if (text.isEmpty() && path == null) null
            else ExerciseStepEntity(exerciseId = exerciseId, stepNo = stepNo, photoPath = path, description = text)
        }
        db.exerciseStepDao().replace(exerciseId, steps)
        return failed
    }

    companion object {
        const val MAX_NAME = 20
        private const val EXTRA_EXERCISE_ID = "exercise_id"
        private const val STATE_PICKING = "picking_step"
        private const val STATE_SAVED = "step_saved_"
        private const val STATE_NEW = "step_new_"
        private const val STATE_REMOVED = "step_removed_"
        /** 단계 사진 미리보기 크기(px) */
        private const val THUMBNAIL_SIDE = 300

        /** 같은 운동인지 비교할 때: 앞뒤 · 중간 공백 제거, 대소문자 무시 */
        fun normalize(name: String): String = name.replace(Regex("\\s+"), "").lowercase()

        /** 운동 추가 */
        /** 넣을 수 있는 MET 범위 (가만히 앉아 있기 1 ~ 아주 힘든 운동 20) */
        const val MIN_MET = 1.0
        const val MAX_MET = 20.0

        fun newIntent(context: Context) = Intent(context, ExerciseEditActivity::class.java)

        /** 내 운동 고치기 */
        fun editIntent(context: Context, exerciseId: Long) =
            Intent(context, ExerciseEditActivity::class.java).putExtra(EXTRA_EXERCISE_ID, exerciseId)
    }
}
