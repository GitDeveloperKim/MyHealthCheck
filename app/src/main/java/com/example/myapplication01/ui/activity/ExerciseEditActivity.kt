package com.example.myapplication01.ui.activity

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MenuItem
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.databinding.ActivityExerciseEditBinding
import com.example.myapplication01.ui.CategoryStyle
import com.example.myapplication01.ui.ExerciseImages
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 운동 직접 추가 (README 기획안 9장 8단계).
 * 이름 · 부위 · 설명을 입력하면 이 사용자만 보는 운동으로 exercise 테이블에 저장한다.
 * 그림은 고른 부위의 기본 그림을 쓴다. 저장하면 운동 목록이 자동으로 갱신된다.
 */
class ExerciseEditActivity : AppCompatActivity() {

    private lateinit var binding: ActivityExerciseEditBinding

    private val categoryButtons by lazy {
        mapOf(
            R.id.categoryChest to ExerciseCategory.CHEST,
            R.id.categoryBack to ExerciseCategory.BACK,
            R.id.categoryLeg to ExerciseCategory.LEG,
            R.id.categoryArm to ExerciseCategory.ARM,
            R.id.categoryAbs to ExerciseCategory.ABS,
        )
    }

    private val selectedCategory: ExerciseCategory?
        get() = categoryButtons[binding.categoryGroup.checkedRadioButtonId]

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityExerciseEditBinding.inflate(layoutInflater)
        setContentView(binding.root)
        setTitle(R.string.exercise_add_title)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        binding.categoryGroup.setOnCheckedChangeListener { _, _ -> updatePreview() }
        binding.saveButton.setOnClickListener { save() }
        updatePreview()
    }

    override fun onOptionsItemSelected(item: MenuItem): Boolean {
        if (item.itemId == android.R.id.home) {
            finish()
            return true
        }
        return super.onOptionsItemSelected(item)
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
            binding.previewText.text = getString(R.string.exercise_add_preview, category.label)
        }
    }

    /** 입력을 확인하고 저장. 잘못된 입력이면 해당 칸에 오류를 표시하고 저장하지 않는다 */
    private fun save() {
        val name = binding.nameInput.text.toString().trim()
        val description = binding.descriptionInput.text.toString().trim()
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
        val ownerId = OwnerId.current(this)
        if (ownerId == null) {
            Toast.makeText(this, R.string.exercise_add_error_login, Toast.LENGTH_SHORT).show()
            return
        }

        binding.saveButton.isEnabled = false
        lifecycleScope.launch {
            val saved = withContext(AppDispatchers.io) {
                val dao = AppDatabase.getInstance(this@ExerciseEditActivity).exerciseDao()
                // 기본 운동 + 내가 추가한 운동 중 같은 이름(대소문자 · 띄어쓰기 무시)이 있으면 추가하지 않는다
                val key = normalize(name)
                if (dao.observeVisible(ownerId).first().any { normalize(it.name) == key }) {
                    false
                } else {
                    dao.insert(
                        ExerciseEntity(
                            ownerId = ownerId,
                            name = name,
                            category = category,
                            description = description.ifEmpty { getString(R.string.exercise_add_default_description, category.label) },
                            imageResName = ExerciseImages.defaultNameFor(category),
                        )
                    )
                    true
                }
            }
            if (saved) {
                Toast.makeText(this@ExerciseEditActivity, getString(R.string.exercise_add_done, name), Toast.LENGTH_SHORT).show()
                finish()
            } else {
                binding.saveButton.isEnabled = true
                binding.nameInput.error = getString(R.string.exercise_add_error_duplicate)
                binding.nameInput.requestFocus()
            }
        }
    }

    companion object {
        const val MAX_NAME = 20

        /** 같은 운동인지 비교할 때: 앞뒤 · 중간 공백 제거, 대소문자 무시 */
        fun normalize(name: String): String = name.replace(Regex("\\s+"), "").lowercase()

        fun newIntent(context: Context) = Intent(context, ExerciseEditActivity::class.java)
    }
}
