package com.example.myapplication01.ui.fragment

import com.example.myapplication01.data.profile.BodyProfiles
import android.app.AlertDialog
import android.content.res.ColorStateList
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.annotation.VisibleForTesting
import androidx.core.content.ContextCompat
import androidx.fragment.app.Fragment
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.AppDispatchers
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.AppDatabase
import com.example.myapplication01.data.db.MealItemEntity
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.MealWithItems
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.diet.FoodRecognizer
import com.example.myapplication01.data.db.FoodSource
import com.example.myapplication01.data.diet.Servings
import com.example.myapplication01.data.energy.EnergyCalculator
import com.example.myapplication01.data.photo.MealPhotoStore
import com.example.myapplication01.databinding.FragmentDietBinding
import com.example.myapplication01.ui.activity.FoodPickerActivity
import com.example.myapplication01.util.OwnerId
import com.example.myapplication01.util.PreferenceManager
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.NumberFormat
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

/**
 * 입력하기 > Diet 탭: 식단 기록 (README 2차 기획 D-1).
 * - 날짜: 오늘부터 ◀ 로 지난 날짜 (미래로는 못 감)
 * - 그날 먹은 kcal (입력한 음식만 — 권장량 채우기는 그래프에서만)
 * - 아침 · 점심 · 저녁 · 간식 카드: 사진, 음식 목록(누르면 인분 고치기 · 지우기), [+ 음식], [안 먹었어요]
 * - 오른쪽 아래 +: 지금 시각에 맞는 끼니로 음식 넣기
 *
 * [newInstance] 에 날짜를 주면 그 날짜부터 연다 (달력 → 지난 날짜 기록 → 식단 고치기).
 */
class DietFragment : Fragment() {

    private var _binding: FragmentDietBinding? = null

    private val date = MutableStateFlow("")

    /** 날짜를 직접 옮기지 않았으면 화면에 들어올 때마다 오늘로 (자정이 지나면 새 날짜) */
    private var followToday = true

    /** 사진을 고르는 중인 끼니 */
    private var pickingFor: MealType? = null

    /** 지금 보이는 식사들 (테스트 · 다이얼로그용) */
    private var meals: Map<MealType, MealWithItems> = emptyMap()

    private val pickPhoto = registerForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        val type = pickingFor
        pickingFor = null
        if (uri != null && type != null) onPhotoPicked(type, uri)
    }

    val shownDate: String get() = date.value

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) {
            arguments?.getString(ARG_DATE)?.let { start ->
                followToday = false
                date.value = minOf(start, AppClock.today()) // 미래 날짜는 열지 않는다
            }
        }
        savedInstanceState?.let {
            followToday = it.getBoolean(STATE_FOLLOW_TODAY, true)
            if (!followToday) date.value = it.getString(STATE_DATE).orEmpty()
            pickingFor = it.getString(STATE_PICKING)?.let(MealType::valueOf)
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putBoolean(STATE_FOLLOW_TODAY, followToday)
        outState.putString(STATE_DATE, date.value)
        outState.putString(STATE_PICKING, pickingFor?.name)
    }

    override fun onCreateView(inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?): View {
        _binding = FragmentDietBinding.inflate(inflater, container, false)
        return _binding!!.root
    }

    @OptIn(ExperimentalCoroutinesApi::class)
    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        super.onViewCreated(view, savedInstanceState)
        val b = _binding ?: return
        b.prevDayButton.setOnClickListener { moveDay(-1) }
        b.nextDayButton.setOnClickListener { moveDay(1) }
        b.addFoodFab.setOnClickListener { openPicker(MealType.forHour(currentHour())) }
        MealType.values().forEach { type ->
            val section = section(type)
            section.findViewById<TextView>(R.id.mealTitle).text = type.label(requireContext())
            section.findViewById<Button>(R.id.addFoodButton).setOnClickListener { openPicker(type) }
            section.findViewById<Button>(R.id.skipButton).setOnClickListener { toggleSkipped(type) }
            section.findViewById<View>(R.id.mealPhotoFrame).setOnClickListener { onPhotoFrameClicked(type) }
        }

        val context = requireContext()
        val ownerId = OwnerId.current(context) ?: return
        val db = AppDatabase.getInstance(context)
        viewLifecycleOwner.lifecycleScope.launch {
            viewLifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                if (followToday || date.value.isEmpty()) date.value = AppClock.today()
                // 신체 정보는 정보 수정에서 돌아올 때(화면에 다시 들어올 때) 다시 읽는다
                val body = BodyProfiles.body(context)
                date.flatMapLatest { d ->
                    val from = RecordDates.plusDays(d, -(EnergyCalculator.ACTIVITY_WINDOW_DAYS - 1))
                    combine(db.mealDao().observeDay(ownerId, d), db.workoutRecordDao().observeDatesBetween(ownerId, from, d)) { meals, dates ->
                        Triple(d, meals, body?.let { EnergyCalculator.recommendedIntake(it, EnergyCalculator.activeDays(dates, d)) })
                    }
                }.collectLatest { (d, list, recommended) ->
                    val byType = list.associateBy { it.meal.mealType }
                    // 기록한 끼니의 식사 알림이 떠 있으면 지운다
                    MealReminder.clearIfRecorded(context, d, byType.keys)
                    bind(d, byType, recommended)
                }
            }
        }
    }

    override fun onDestroyView() {
        _binding = null
        super.onDestroyView()
    }

    private fun section(type: MealType): View {
        val b = _binding!!
        return when (type) {
            MealType.BREAKFAST -> b.mealBreakfast.root
            MealType.LUNCH -> b.mealLunch.root
            MealType.DINNER -> b.mealDinner.root
            MealType.SNACK -> b.mealSnack.root
        }
    }

    private suspend fun bind(shown: String, byType: Map<MealType, MealWithItems>, recommended: Int?) {
        val b = _binding ?: return
        meals = byType
        val today = AppClock.today()
        b.dietDate.text = dateLabel(shown, today)
        b.nextDayButton.isEnabled = shown < today
        b.nextDayButton.alpha = if (shown < today) 1f else 0.3f
        val total = byType.values.sumOf { it.kcal }
        b.dietTotal.text = getString(R.string.diet_kcal, formatKcal(total))
        bindGoal(total, recommended)
        for (type in MealType.values()) bindSection(type, byType[type])
    }

    /** 권장 섭취량 대비 막대 (그날까지 최근 7일 운동으로 정한 권장량). 신체 정보가 없으면 숨김 */
    private fun bindGoal(total: Int, recommended: Int?) {
        val b = _binding ?: return
        val visible = recommended != null && recommended > 0
        b.dietGoalBar.visibility = if (visible) View.VISIBLE else View.GONE
        b.dietGoalText.visibility = if (visible) View.VISIBLE else View.GONE
        if (!visible) return
        val percent = (total * 100.0 / recommended!!).roundToInt()
        b.dietGoalBar.progress = percent.coerceAtMost(100)
        b.dietGoalBar.progressTintList = ColorStateList.valueOf(
            ContextCompat.getColor(requireContext(), if (percent > 100) R.color.load_red else R.color.record_accent)
        )
        b.dietGoalText.text = getString(R.string.diet_goal, formatKcal(recommended), percent)
    }

    private suspend fun bindSection(type: MealType, meal: MealWithItems?) {
        val section = section(type)
        val items = meal?.sortedItems.orEmpty()
        val skipped = meal?.meal?.skipped == true
        section.setBackgroundResource(if (skipped) R.drawable.bg_meal_card_skipped else R.drawable.bg_meal_card)
        section.findViewById<TextView>(R.id.mealKcal).text =
            if (meal == null) "" else getString(R.string.diet_kcal, formatKcal(meal.kcal))

        val list = section.findViewById<LinearLayout>(R.id.mealItems)
        list.removeAllViews()
        items.forEach { item ->
            val row = layoutInflater.inflate(R.layout.item_meal_food, list, false)
            row.findViewById<TextView>(R.id.foodName).text = getString(R.string.diet_food_line, FoodCatalog.get(requireContext()).itemName(requireContext(), item.foodCode, item.name), Servings.label(requireContext(), item.servings))
            row.findViewById<TextView>(R.id.foodKcal).text = getString(R.string.diet_kcal, formatKcal(item.kcal))
            row.setOnClickListener { editItem(item) }
            list.addView(row)
        }

        val status = section.findViewById<TextView>(R.id.mealStatus)
        val statusText = when {
            skipped -> getString(R.string.diet_status_skipped)
            meal == null -> getString(R.string.diet_status_none)
            items.isEmpty() -> getString(R.string.diet_status_photo_only)
            else -> null
        }
        status.text = statusText
        status.visibility = if (statusText == null) View.GONE else View.VISIBLE

        // "안 먹었어요"는 음식 · 사진이 없는 아침 · 점심 · 저녁에만 (간식은 원래 안 채우므로 필요 없음)
        val skipButton = section.findViewById<Button>(R.id.skipButton)
        skipButton.setText(if (skipped) R.string.diet_unskip else R.string.diet_skip)
        val canSkip = type != MealType.SNACK && (skipped || meal == null)
        skipButton.visibility = if (canSkip) View.VISIBLE else View.GONE

        val photoPath = meal?.meal?.photoPath
        val bitmap = photoPath?.let { path ->
            val context = requireContext().applicationContext
            withContext(AppDispatchers.io) { MealPhotoStore.get(context).load(path)?.let(::thumbnail) }
        }
        if (_binding == null) return
        val photo = section.findViewById<ImageView>(R.id.mealPhoto)
        photo.setImageBitmap(bitmap)
        photo.visibility = if (bitmap != null) View.VISIBLE else View.GONE
        section.findViewById<View>(R.id.mealPhotoPlaceholder).visibility = if (bitmap != null) View.GONE else View.VISIBLE
    }

    private fun moveDay(days: Int) {
        val today = AppClock.today()
        val next = RecordDates.plusDays(date.value.ifEmpty { today }, days)
        if (next > today) return
        followToday = next == today
        date.value = next
    }

    private fun openPicker(type: MealType) {
        val d = date.value.ifEmpty { AppClock.today() }
        startActivity(FoodPickerActivity.newIntent(requireContext(), d, type))
    }

    private fun toggleSkipped(type: MealType) {
        val context = requireContext().applicationContext
        val ownerId = OwnerId.current(context) ?: return
        val skip = meals[type]?.meal?.skipped != true
        val d = date.value
        viewLifecycleOwner.lifecycleScope.launch {
            val done = DietRepository.of(context).setSkipped(ownerId, d, type, skip)
            if (!done) Toast.makeText(context, R.string.diet_skip_not_allowed, Toast.LENGTH_SHORT).show()
        }
    }

    private fun onPhotoFrameClicked(type: MealType) {
        if (meals[type]?.meal?.photoPath == null) {
            launchPhotoPicker(type)
            return
        }
        val items = mutableListOf(getString(R.string.diet_photo_change), getString(R.string.diet_photo_remove))
        if (FoodRecognizer.hasModel(requireContext())) items += getString(R.string.diet_photo_find)
        AlertDialog.Builder(requireContext())
            .setTitle(type.label(requireContext()))
            .setItems(items.toTypedArray()) { _, which ->
                when (which) {
                    0 -> launchPhotoPicker(type)
                    1 -> removePhoto(type)
                    else -> findFoods(type, auto = false)
                }
            }
            .show()
    }

    private fun launchPhotoPicker(type: MealType) {
        pickingFor = type
        pickPhoto.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
    }

    /** 갤러리에서 고른 사진을 그 끼니의 사진으로 저장하고, 저장되면 사진 속 음식 후보를 보여준다 */
    @VisibleForTesting
    fun onPhotoPicked(type: MealType, uri: Uri) {
        val context = requireContext().applicationContext
        val ownerId = OwnerId.current(context) ?: return
        val d = date.value
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = DietRepository.of(context).savePhoto(context.contentResolver, uri, ownerId, d, type)
            if (!saved) Toast.makeText(context, R.string.diet_photo_save_failed, Toast.LENGTH_SHORT).show()
            else findFoods(type, auto = true)
        }
    }

    /**
     * 사진으로 음식 찾기 (README 2차 기획 D-3): 그 끼니 사진 → 기기 안 모델 → 음식 후보 3개 → 고르면 1인분으로 넣기.
     * auto = 사진을 넣자마자 자동으로 (모델이 없거나 못 찾으면 조용히 / 짧은 안내만).
     */
    @VisibleForTesting
    fun findFoods(type: MealType, auto: Boolean) {
        val context = requireContext().applicationContext
        val ownerId = OwnerId.current(context) ?: return
        val d = date.value
        viewLifecycleOwner.lifecycleScope.launch {
            val recognizer = withContext(AppDispatchers.io) { FoodRecognizer.get(context) }
            if (recognizer == null) {
                if (!auto) Toast.makeText(context, R.string.diet_find_unavailable, Toast.LENGTH_SHORT).show()
                return@launch
            }
            val result = withContext(AppDispatchers.io) {
                val path = AppDatabase.getInstance(context).mealDao().getMeal(ownerId, d, type)?.photoPath
                val bitmap = path?.let { MealPhotoStore.get(context).load(it) }
                bitmap?.let { recognizer.recognize(it) }
            }
            if (_binding == null) return@launch
            when {
                result == null -> if (!auto) Toast.makeText(context, R.string.diet_photo_save_failed, Toast.LENGTH_SHORT).show()
                result.candidates.isEmpty() ->
                    if (auto) Toast.makeText(context, R.string.diet_find_none, Toast.LENGTH_SHORT).show()
                    else AlertDialog.Builder(requireContext())
                        .setMessage(R.string.diet_find_none)
                        .setPositiveButton(R.string.diet_find_pick_myself) { _, _ -> openPicker(type) }
                        .setNegativeButton(R.string.diet_find_close, null)
                        .show()
                else -> showCandidates(type, d, result)
            }
        }
    }

    private fun showCandidates(type: MealType, d: String, result: FoodRecognizer.Result) {
        val labels = result.candidates.map { c ->
            getString(R.string.diet_find_item, c.food.name(requireContext()), c.food.serving(requireContext()), formatKcal(c.food.kcal), (c.confidence * 100).roundToInt())
        }
        AlertDialog.Builder(requireContext())
            .setTitle(if (result.sure) R.string.diet_find_title else R.string.diet_find_title_unsure)
            .setItems(labels.toTypedArray()) { _, which -> addRecognized(type, d, result.candidates[which].food) }
            .setNeutralButton(R.string.diet_find_pick_myself) { _, _ -> openPicker(type) }
            .setNegativeButton(R.string.diet_find_close, null)
            .show()
    }

    /** 고른 후보를 1인분으로 넣는다 (인분은 음식 줄을 눌러 고침) */
    private fun addRecognized(type: MealType, d: String, food: FoodCatalog.Food) {
        val context = requireContext().applicationContext
        val ownerId = OwnerId.current(context) ?: return
        viewLifecycleOwner.lifecycleScope.launch {
            DietRepository.of(context).addItem(ownerId, d, type, food.name, food.kcal, 1.0, food.code, FoodSource.PHOTO)
            Toast.makeText(context, getString(R.string.diet_find_added, type.label(requireContext()), food.name(requireContext()), formatKcal(food.kcal)), Toast.LENGTH_LONG).show()
        }
    }

    private fun removePhoto(type: MealType) {
        val context = requireContext().applicationContext
        val ownerId = OwnerId.current(context) ?: return
        val d = date.value
        viewLifecycleOwner.lifecycleScope.launch { DietRepository.of(context).removePhoto(ownerId, d, type) }
    }

    /**
     * 음식 고치기: 목록 음식이면 인분 고르기, 직접 넣은 음식이면 이름 · kcal 고치기. 둘 다 [지우기] 가능.
     */
    private fun editItem(item: MealItemEntity) {
        val context = requireContext()
        val food = FoodCatalog.get(context).byCode(item.foodCode)
        val builder = AlertDialog.Builder(context)
            .setNegativeButton(R.string.diet_item_delete) { _, _ -> deleteItem(item) }
        if (food != null) {
            val choices = Servings.CHOICES
            val labels = choices.map { getString(R.string.food_serving_choice, Servings.label(requireContext(), it), formatKcal(food.kcalFor(it))) }
            builder.setTitle("${food.name(context)} · ${food.serving(context)}")
                .setSingleChoiceItems(labels.toTypedArray(), choices.indexOf(item.servings)) { dialog, which ->
                    val servings = choices[which]
                    updateItem(item.copy(servings = servings, kcal = food.kcalFor(servings)))
                    dialog.dismiss()
                }
                .show()
        } else {
            val view = layoutInflater.inflate(R.layout.dialog_manual_food, null)
            val name = view.findViewById<EditText>(R.id.manualFoodName).apply { setText(item.name) }
            val kcal = view.findViewById<EditText>(R.id.manualFoodKcal).apply { setText(item.kcal.toString()) }
            val dialog = builder.setTitle(item.name)
                .setView(view)
                .setPositiveButton(R.string.diet_item_save, null)
                .show()
            dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
                val input = ManualFoodInput.read(name, kcal) ?: return@setOnClickListener
                updateItem(item.copy(name = input.first, kcal = input.second))
                dialog.dismiss()
            }
        }
    }

    private fun updateItem(item: MealItemEntity) {
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch { DietRepository.of(context).updateItem(item) }
    }

    private fun deleteItem(item: MealItemEntity) {
        val context = requireContext().applicationContext
        viewLifecycleOwner.lifecycleScope.launch {
            DietRepository.of(context).deleteItem(item.id)
            Toast.makeText(context, context.getString(R.string.diet_item_deleted, FoodCatalog.get(context).itemName(context, item.foodCode, item.name)), Toast.LENGTH_SHORT).show()
        }
    }

    private fun dateLabel(shown: String, today: String): String {
        val pretty = RecordFragment.prettyDateWithWeekday(shown)
        return when (shown) {
            today -> getString(R.string.diet_date_today, pretty)
            RecordDates.plusDays(today, -1) -> getString(R.string.diet_date_yesterday, pretty)
            else -> pretty
        }
    }

    private fun currentHour(): Int = Calendar.getInstance().apply { timeInMillis = AppClock.now() }.get(Calendar.HOUR_OF_DAY)

    companion object {
        private const val STATE_FOLLOW_TODAY = "follow_today"
        private const val STATE_DATE = "date"
        private const val STATE_PICKING = "picking_for"
        private const val THUMB_SIDE = 192
        private const val ARG_DATE = "start_date"

        /** date(yyyy-MM-dd) 를 주면 그 날짜부터, 없으면 오늘 */
        fun newInstance(date: String? = null) = DietFragment().apply {
            if (date != null) arguments = androidx.core.os.bundleOf(ARG_DATE to date)
        }

        fun formatKcal(kcal: Int): String = NumberFormat.getIntegerInstance(Locale.KOREA).format(kcal)

        private fun thumbnail(source: Bitmap): Bitmap {
            val scale = THUMB_SIDE.toFloat() / maxOf(source.width, source.height)
            if (scale >= 1f) return source
            val result = Bitmap.createScaledBitmap(source, (source.width * scale).toInt().coerceAtLeast(1), (source.height * scale).toInt().coerceAtLeast(1), true)
            if (result !== source) source.recycle()
            return result
        }
    }
}

/** 직접 입력 칸(이름 + kcal) 읽기 — 잘못되면 칸에 오류를 표시하고 null */
object ManualFoodInput {
    const val MAX_KCAL = 5000

    fun read(nameInput: EditText, kcalInput: EditText): Pair<String, Int>? {
        val name = nameInput.text.toString().trim()
        val kcal = kcalInput.text.toString().trim().toIntOrNull()
        if (name.isEmpty()) {
            nameInput.error = nameInput.context.getString(R.string.food_manual_name_error)
            return null
        }
        if (kcal == null || kcal !in 0..MAX_KCAL) {
            kcalInput.error = kcalInput.context.getString(R.string.food_manual_kcal_error)
            return null
        }
        return name to kcal
    }
}
