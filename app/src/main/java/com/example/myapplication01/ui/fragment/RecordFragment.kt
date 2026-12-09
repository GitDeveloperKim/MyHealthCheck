package com.example.myapplication01.ui.fragment

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.data.profile.BodyProfiles
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AlertDialog
import androidx.core.os.bundleOf
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.R
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.WorkoutRecorder
import com.google.android.material.snackbar.Snackbar
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.databinding.DialogRecordEditBinding
import com.example.myapplication01.databinding.FragmentRecordBinding
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.adapter.RecordAdapter
import com.example.myapplication01.ui.exercise.WorkoutInputs
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 기록 화면 — 오늘의 오운완 (README 기획안 1장).
 * - 위: 오늘의 사진(하루 1장). 누르면 갤러리에서 골라 교체.
 * - 아래: 오늘의 운동 기록, 운동한 시간 순서대로.
 * - 맨 아래: 그날 식단 합계 · 끼니별 kcal (README 2차 기획 E-4). 오늘이면 누르면 입력하기의 Diet 탭.
 * - 오늘 기록만 보여준다. 날짜가 바뀌면(화면에 다시 들어올 때) 새 날짜로 비워진다.
 * - 운동 기록을 누르면 고치기(세트 · 횟수 · 무게, 유산소는 분), 길게 누르면 지우기.
 *
 * [newInstance] 에 날짜를 넘기면 그날의 기록 (Calendar 탭에서 지난 날짜를 눌렀을 때).
 * 사진은 보기만 하고, 운동 기록은 고치기 · 지우기, 식단 카드를 누르면 그날 식단 고치기.
 */
class RecordFragment : Fragment() {

    private var binding: FragmentRecordBinding? = null
    private val adapter = RecordAdapter(onClick = ::editRecord, onLongClick = ::confirmDelete)

    /** null = 오늘 */
    private val fixedDate: String? get() = arguments?.getString(ARG_DATE)

    /** 지난 날짜 (달력에서 연 기록): 사진은 바꿀 수 없다 */
    private val readOnly: Boolean get() = fixedDate != null

    /** 지금 화면에 보이는 날짜 (화면에 들어올 때마다 다시 정한다) */
    private var shownDate: String = ""

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        uri?.let(::onPhotoPicked)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        val b = FragmentRecordBinding.inflate(inflater, container, false)
        binding = b
        return b.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = binding ?: return
        b.recordList.adapter = adapter
        b.placeholderBody.setImageResource(R.drawable.ic_muscles)
        viewLifecycleOwner.lifecycleScope.launch {
            if (BodyProfiles.get(requireContext())?.sex == Sex.FEMALE) binding?.placeholderBody?.setImageResource(R.drawable.ic_muscles_female)
        }
        b.photoCard.clipToOutline = true
        if (readOnly) {
            b.photoCard.isClickable = false
            b.photoCard.foreground = null
            b.cameraCircle.visibility = View.GONE
            b.placeholderTitle.text = getString(R.string.record_photo_none)
            b.placeholderMessage.visibility = View.GONE
            b.emptyMessage.setText(R.string.record_empty_date)
            b.goExerciseListButton.visibility = View.GONE
            // 그날 식단 고치기 (음식 넣기 · 인분 · 지우기 · 안 먹었어요)
            b.dietCard.setOnClickListener { fixedDate?.let { (activity as? MainActivity)?.showDietOf(it) } }
        } else {
            b.dietCard.setOnClickListener { (activity as? MainActivity)?.showDiet() }
            b.photoCard.setOnClickListener {
                pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
            }
            b.goExerciseListButton.setOnClickListener { (activity as? MainActivity)?.showExerciseList() }
        }

        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        val db = AppDatabase.getInstance(context)

        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                // 오늘 화면은 들어올 때마다 날짜를 다시 정한다 → 자정이 지나면 새 날짜(빈 화면)
                val date = fixedDate ?: AppClock.today()
                shownDate = date
                bindHeader(date)
                launch {
                    db.workoutRecordDao().observeByDate(ownerId, date).collect { records ->
                        adapter.submitList(records)
                        binding?.emptyView?.visibility = if (records.isEmpty()) View.VISIBLE else View.GONE
                        binding?.recordDeleteHint?.visibility = if (records.isEmpty()) View.GONE else View.VISIBLE
                    }
                }
                launch {
                    db.mealDao().observeDay(ownerId, date).collect(::showDiet)
                }
                launch {
                    db.dailyPhotoDao().observe(ownerId, date).collect { photo ->
                        val bitmap = photo?.let {
                            withContext(AppDispatchers.io) { PhotoStore.get(context).load(ownerId, date) }
                        }
                        showPhoto(bitmap, date)
                    }
                }
            }
        }
    }

    /**
     * 기록을 길게 누르면: "이 운동 기록을 지울까요?" + 어떤 기록인지 → [지우기] 면 DB 에서 지운다.
     * 지난 날짜(달력에서 연 기록)에서도 지울 수 있다. 목록 · 그래프 · 달력 · kcal 은 DB 를 지켜보고 있어 바로 바뀐다.
     */
    @VisibleForTesting
    fun confirmDelete(record: WorkoutRecordEntity) {
        val context = context ?: return
        AlertDialog.Builder(context)
            .setTitle(R.string.record_delete_title)
            .setMessage(
                getString(
                    R.string.record_delete_message,
                    DefaultExerciseGuides.displayName(context, record.exerciseName),
                    RecordAdapter.formatWhen(record.startedAt),
                    RecordAdapter.detail(context, record),
                )
            )
            .setPositiveButton(R.string.record_delete_confirm) { _, _ -> delete(record) }
            .setNegativeButton(R.string.record_delete_cancel, null)
            .show()
    }

    /**
     * 기록을 누르면: 세트 · 횟수 · 무게(비우면 맨몸), 유산소는 분을 고친다. [지우기] 는 길게 누른 것과 같다.
     * 운동 이름 · 날짜 · 시각은 그대로. 값이 잘못되면 창을 닫지 않고 칸에 알려 준다.
     */
    @VisibleForTesting
    fun editRecord(record: WorkoutRecordEntity) {
        val context = context ?: return
        val cardio = record.category == ExerciseCategory.CARDIO
        val form = DialogRecordEditBinding.inflate(layoutInflater)
        form.editRecordWhen.text = RecordAdapter.formatWhen(record.startedAt)
        form.editStrengthRow.visibility = if (cardio) View.GONE else View.VISIBLE
        form.editWeightRow.visibility = if (cardio) View.GONE else View.VISIBLE
        form.editCardioRow.visibility = if (cardio) View.VISIBLE else View.GONE
        form.editSetsInput.setText(record.sets.toString())
        form.editRepsInput.setText(record.reps.toString())
        form.editWeightInput.setText(record.weightKg?.let(WorkoutInputs::formatKg).orEmpty())
        val shownMinutes = (record.exerciseMs / 60_000.0).roundToInt()
        form.editMinutesInput.setText(shownMinutes.toString())

        val dialog = AlertDialog.Builder(context)
            .setTitle(getString(R.string.record_edit_title, DefaultExerciseGuides.displayName(context, record.exerciseName)))
            .setView(form.root)
            .setPositiveButton(R.string.record_edit_save, null)
            .setNegativeButton(R.string.record_delete_cancel, null)
            .setNeutralButton(R.string.record_delete_confirm) { _, _ -> confirmDelete(record) }
            .create()
        dialog.setOnShowListener {
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val edited = if (cardio) {
                    val minutes = readCount(form.editMinutesInput, WorkoutInputs.MIN_MINUTES, WorkoutInputs.MAX_MINUTES)
                        ?: return@setOnClickListener
                    // 분을 그대로 두면 초까지 원래 기록 유지 (30:12 → 30분으로 깎지 않음)
                    if (minutes == shownMinutes) record else record.copy(exerciseMs = minutes * 60_000L)
                } else {
                    val sets = readCount(form.editSetsInput, 1, WorkoutInputs.MAX_SETS) ?: return@setOnClickListener
                    val reps = readCount(form.editRepsInput, 1, WorkoutInputs.MAX_REPS) ?: return@setOnClickListener
                    val weight = when (val w = WorkoutInputs.readWeight(form.editWeightInput.text.toString())) {
                        WorkoutInputs.Weight.Bodyweight -> null
                        is WorkoutInputs.Weight.Kg -> w.kg
                        WorkoutInputs.Weight.Invalid -> {
                            form.editWeightInput.error = getString(R.string.exercise_weight_error)
                            form.editWeightInput.requestFocus()
                            return@setOnClickListener
                        }
                    }
                    record.copy(sets = sets, reps = reps, weightKg = weight)
                }
                dialog.dismiss()
                if (edited != record) update(edited)
            }
        }
        dialog.show()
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

    /** 고친 값을 저장. 목록 · 그래프 · kcal · 최고 기록은 DB 를 지켜보고 있어 바로 바뀐다 */
    private fun update(record: WorkoutRecordEntity) {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val updated = withContext(AppDispatchers.io) {
                AppDatabase.getInstance(appContext).workoutRecordDao().updateAmount(
                    record.ownerId, record.id, record.sets, record.reps, record.weightKg, record.exerciseMs,
                )
            }
            if (updated > 0) Toast.makeText(appContext, R.string.record_edited, Toast.LENGTH_SHORT).show()
        }
    }

    private fun delete(record: WorkoutRecordEntity) {
        val appContext = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            val deleted = withContext(AppDispatchers.io) {
                AppDatabase.getInstance(appContext).workoutRecordDao().delete(record.ownerId, record.id)
            }
            if (deleted > 0) showUndo(record)
        }
    }

    /**
     * 아래에 "운동 기록을 지웠어요 [되돌리기]" (5초). 되돌리기를 누르면 같은 기록(같은 id · 내용)을 다시 넣는다.
     * 아래 탭 바로 위에 띄운다.
     */
    @android.annotation.SuppressLint("WrongConstant") // setDuration 은 밀리초도 받는다 (5초)
    private fun showUndo(record: WorkoutRecordEntity) {
        val root = binding?.root ?: return
        val activity = activity ?: return
        val appContext = activity.applicationContext
        Snackbar.make(root, R.string.record_deleted, Snackbar.LENGTH_LONG)
            .setDuration(UNDO_DURATION_MS)
            .apply { activity.findViewById<View>(R.id.bottomNav)?.let { setAnchorView(it) } }
            .setAction(R.string.record_delete_undo) {
                // 화면을 나가도 되살리기는 끝까지 (Activity 범위)
                (activity as? androidx.lifecycle.LifecycleOwner)?.lifecycleScope?.launch {
                    withContext(AppDispatchers.io) { WorkoutRecorder.restore(appContext, record) }
                }
            }
            .show()
    }

    override fun onDestroyView() {
        binding?.recordList?.adapter = null
        binding = null
        super.onDestroyView()
    }

    private fun bindHeader(date: String) {
        val b = binding ?: return
        val pretty = prettyDate(date)
        b.recordTitle.text = if (readOnly) getString(R.string.record_title_date, pretty) else getString(R.string.record_title_today)
        b.recordDate.text = prettyDateWithWeekday(date)
    }

    /** 식단 카드: 합계 + "아침 400 · 점심 920 · 저녁 안 먹음" (기록한 끼니만, 아침 → 간식 순) */
    private fun showDiet(meals: List<MealWithItems>) {
        val b = binding ?: return
        // 지난 날짜: 기록이 있으면 "식단 고치기 ›", 없으면 "식단 입력 ›"
        if (readOnly) b.dietCardGo.setText(if (meals.isEmpty()) R.string.record_diet_go else R.string.record_diet_edit)
        if (meals.isEmpty()) {
            b.dietCardTotal.text = ""
            b.dietCardMeals.setText(if (readOnly) R.string.record_diet_none_date else R.string.record_diet_none_today)
            return
        }
        b.dietCardTotal.text = getString(R.string.record_diet_total, DietFragment.formatKcal(meals.sumOf { it.kcal }))
        b.dietCardMeals.text = meals.sortedBy { it.meal.mealType.ordinal }.joinToString(" · ") { meal ->
            val label = meal.meal.mealType.label(requireContext())
            if (meal.meal.skipped) getString(R.string.record_diet_skipped, label)
            else getString(R.string.record_diet_meal, label, DietFragment.formatKcal(meal.kcal))
        }
    }

    private fun showPhoto(bitmap: Bitmap?, date: String) {
        val b = binding ?: return
        val hasPhoto = bitmap != null
        b.photoView.setImageBitmap(bitmap)
        b.photoView.visibility = if (hasPhoto) View.VISIBLE else View.GONE
        b.dateBadge.visibility = if (hasPhoto) View.VISIBLE else View.GONE
        b.dateBadge.text = getString(R.string.record_photo_badge, prettyDate(date))
        b.placeholderBody.visibility = if (hasPhoto) View.GONE else View.VISIBLE
        b.placeholderContent.visibility = if (hasPhoto) View.GONE else View.VISIBLE
        b.photoCard.setBackgroundResource(if (hasPhoto) R.drawable.bg_photo_card else R.drawable.bg_photo_placeholder)
        b.photoHint.visibility = if (hasPhoto && !readOnly) View.VISIBLE else View.GONE
    }

    /** 갤러리에서 고른 사진을 지금 보이는 날짜(오늘)의 사진으로 저장. 저장되면 DB 가 바뀌어 화면이 자동으로 갱신된다 */
    @VisibleForTesting
    fun onPhotoPicked(uri: Uri) {
        if (readOnly) return
        val context = context?.applicationContext ?: return
        val ownerId = OwnerId.current(context) ?: return
        val date = shownDate.ifEmpty { AppClock.today() }
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = withContext(AppDispatchers.io) {
                PhotoStore.get(context).saveFromUri(context.contentResolver, uri, ownerId, date)
            }
            if (!saved) Toast.makeText(context, R.string.record_photo_save_failed, Toast.LENGTH_SHORT).show()
        }
    }

    companion object {
        private const val ARG_DATE = "date"

        /** 지운 뒤 [되돌리기] 를 누를 수 있는 시간 */
        const val UNDO_DURATION_MS = 5_000

        /** date 가 null 이면 오늘(사진 추가 가능), 날짜를 주면 그날의 기록을 보기 전용으로 */
        fun newInstance(date: String? = null) = RecordFragment().apply {
            if (date != null) arguments = bundleOf(ARG_DATE to date)
        }

        /** 2026-12-01 → 2026.12.01 */
        fun prettyDate(date: String): String = date.replace('-', '.')

        /** 2026-12-01 → 2026.12.01 (화) */
        fun prettyDateWithWeekday(date: String): String {
            val parsed = SimpleDateFormat("yyyy-MM-dd", Locale.US).parse(date) ?: return prettyDate(date)
            return SimpleDateFormat("yyyy.MM.dd (E)", Locale.getDefault()).format(parsed)
        }
    }
}
