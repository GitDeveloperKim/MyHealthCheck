package com.example.myapplication01.ui.fragment

import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.data.profile.BodyProfiles
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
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
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.photo.PhotoStore
import com.example.myapplication01.databinding.FragmentRecordBinding
import com.example.myapplication01.ui.activity.MainActivity
import com.example.myapplication01.ui.adapter.RecordAdapter
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import com.example.myapplication01.vo.Sex
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Locale

/**
 * 기록 화면 — 오늘의 오운완 (README 기획안 1장).
 * - 위: 오늘의 사진(하루 1장). 누르면 갤러리에서 골라 교체.
 * - 아래: 오늘의 운동 기록, 운동한 시간 순서대로.
 * - 맨 아래: 그날 식단 합계 · 끼니별 kcal (README 2차 기획 E-4). 오늘이면 누르면 입력하기의 Diet 탭.
 * - 오늘 기록만 보여준다. 날짜가 바뀌면(화면에 다시 들어올 때) 새 날짜로 비워진다.
 *
 * [newInstance] 에 날짜를 넘기면 그날의 기록을 **보기 전용**으로 보여준다 (Calendar 탭에서 사용 예정).
 */
class RecordFragment : Fragment() {

    private var binding: FragmentRecordBinding? = null
    private val adapter = RecordAdapter(onLongClick = ::confirmDelete)

    /** null = 오늘 */
    private val fixedDate: String? get() = arguments?.getString(ARG_DATE)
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
            b.dietCard.isClickable = false
            b.dietCard.foreground = null
            b.dietCardGo.visibility = View.GONE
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
