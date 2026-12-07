package com.example.myapplication01.ui.activity

import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.annotation.VisibleForTesting
import androidx.appcompat.app.AppCompatActivity
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.RecyclerView
import com.example.myapplication01.R
import com.example.myapplication01.data.AppClock
import com.example.myapplication01.data.RecordDates
import com.example.myapplication01.data.db.MealItemEntity
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.diet.DietRepository
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.diet.Servings
import com.example.myapplication01.databinding.ActivityFoodPickerBinding
import com.example.myapplication01.ui.fragment.DietFragment.Companion.formatKcal
import com.example.myapplication01.ui.fragment.ManualFoodInput
import com.example.myapplication01.ui.fragment.RecordFragment
import com.example.myapplication01.util.OwnerId
import kotlinx.coroutines.launch

/**
 * 음식 넣기 (README 2차 기획 D-1 · D-2).
 * - 식사 종류 (처음엔 연 곳 / 지금 시각에 맞춰)
 * - 음식 목록에서 찾기(이름 · 다른 이름 · 초성) → 인분(½ · 1 · 1½ · 2) 고르면 바로 넣음. 여러 개 이어서 넣을 수 있다.
 * - 직접 입력 (이름 + kcal), 최근 먹은 음식, "어제 ○○과 같게"
 * - [다 넣었어요] / 뒤로 → Diet 화면 (DB 를 보고 있어서 바로 반영됨)
 */
class FoodPickerActivity : AppCompatActivity() {

    private lateinit var binding: ActivityFoodPickerBinding
    private lateinit var catalog: FoodCatalog
    private lateinit var date: String
    private var ownerId: String? = null
    private val adapter = FoodPickAdapter(::onRowClicked)
    private var recent: List<MealItemEntity> = emptyList()

    var mealType: MealType = MealType.SNACK
        private set

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityFoodPickerBinding.inflate(layoutInflater)
        setContentView(binding.root)
        supportActionBar?.setDisplayHomeAsUpEnabled(true)

        ownerId = OwnerId.current(this)
        if (ownerId == null) {
            finish()
            return
        }
        catalog = FoodCatalog.get(this)
        date = intent.getStringExtra(EXTRA_DATE)?.takeIf { it.matches(DATE) && it <= AppClock.today() } ?: AppClock.today()
        mealType = (savedInstanceState?.getString(STATE_MEAL) ?: intent.getStringExtra(EXTRA_MEAL_TYPE))
            ?.let { runCatching { MealType.valueOf(it) }.getOrNull() } ?: MealType.forHour(12)

        binding.pickerDate.text = RecordFragment.prettyDateWithWeekday(date)
        binding.mealTypeGroup.check(RADIO_IDS.getValue(mealType))
        binding.mealTypeGroup.setOnCheckedChangeListener { _, checkedId ->
            RADIO_IDS.entries.firstOrNull { it.value == checkedId }?.let {
                mealType = it.key
                updateSameAsYesterday()
            }
        }
        updateSameAsYesterday()
        binding.foodList.adapter = adapter
        binding.foodSearch.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
            override fun afterTextChanged(s: Editable?) = showList()
        })
        binding.manualButton.setOnClickListener { showManualDialog() }
        binding.sameAsYesterdayButton.setOnClickListener { copyYesterday() }
        binding.doneButton.setOnClickListener { finish() }
        showList()
        loadRecent()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_MEAL, mealType.name)
    }

    override fun onSupportNavigateUp(): Boolean {
        finish()
        return true
    }

    private fun loadRecent() {
        val owner = ownerId ?: return
        lifecycleScope.launch {
            recent = DietRepository.of(applicationContext).recentItems(owner)
            showList()
        }
    }

    /** 검색어가 없으면 최근 먹은 음식 + 전체 목록, 있으면 찾은 음식 */
    private fun showList() {
        val query = binding.foodSearch.text.toString().trim()
        val rows = mutableListOf<Row>()
        if (query.isEmpty()) {
            if (recent.isNotEmpty()) {
                rows += Row.Header(getString(R.string.food_header_recent))
                recent.forEach { rows += Row.Recent(it) }
            }
            rows += Row.Header(getString(R.string.food_header_all))
            catalog.foods.forEach { rows += Row.Food(it) }
            rows += Row.Header(getString(R.string.food_list_source)) // kcal 출처 (목록 맨 아래)
        } else {
            catalog.search(query).forEach { rows += Row.Food(it) }
        }
        adapter.submit(rows)
        val noResult = query.isNotEmpty() && rows.isEmpty()
        binding.noResultText.text = if (noResult) getString(R.string.food_no_result, query) else ""
        binding.noResultText.visibility = if (noResult) View.VISIBLE else View.GONE
    }

    private fun onRowClicked(row: Row) {
        when (row) {
            is Row.Food -> chooseServings(row.food)
            is Row.Recent -> {
                val food = catalog.byCode(row.item.foodCode)
                if (food != null) chooseServings(food) else addManual(row.item.name, row.item.kcal)
            }
            is Row.Header -> Unit
        }
    }

    /** 인분 고르기 → 바로 넣기 */
    private fun chooseServings(food: FoodCatalog.Food) {
        val labels = Servings.CHOICES.map { getString(R.string.food_serving_choice, Servings.label(this, it), formatKcal(food.kcalFor(it))) }
        AlertDialog.Builder(this)
            .setTitle("${food.name(this)} · ${food.serving(this)}")
            .setItems(labels.toTypedArray()) { _, which -> addFood(food, Servings.CHOICES[which]) }
            .setNegativeButton(android.R.string.cancel, null)
            .show()
    }

    @VisibleForTesting
    fun addFood(food: FoodCatalog.Food, servings: Double) {
        val owner = ownerId ?: return
        val type = mealType
        lifecycleScope.launch {
            DietRepository.of(applicationContext).addFood(owner, date, type, food, servings)
            showAdded(type, food.name(this@FoodPickerActivity), Servings.label(this@FoodPickerActivity, servings), food.kcalFor(servings))
        }
    }

    private fun addManual(name: String, kcal: Int) {
        val owner = ownerId ?: return
        val type = mealType
        lifecycleScope.launch {
            DietRepository.of(applicationContext).addItem(owner, date, type, name, kcal)
            showAdded(type, name, Servings.label(this@FoodPickerActivity, 1.0), kcal)
        }
    }

    private fun showAdded(type: MealType, name: String, servings: String, kcal: Int) {
        binding.addedText.text = getString(R.string.food_added, type.label(this@FoodPickerActivity), name, servings, formatKcal(kcal))
        binding.addedText.visibility = View.VISIBLE
        loadRecent()
    }

    private fun showManualDialog() {
        val view = layoutInflater.inflate(R.layout.dialog_manual_food, null)
        val name = view.findViewById<EditText>(R.id.manualFoodName)
        val kcal = view.findViewById<EditText>(R.id.manualFoodKcal)
        name.setText(binding.foodSearch.text.toString().trim()) // 목록에 없던 검색어를 그대로
        val dialog = AlertDialog.Builder(this)
            .setTitle(R.string.food_manual_title)
            .setView(view)
            .setPositiveButton(R.string.food_manual_add, null)
            .setNegativeButton(android.R.string.cancel, null)
            .show()
        // 잘못 넣었을 때 창이 닫히지 않게 버튼을 직접 처리
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            val input = ManualFoodInput.read(name, kcal) ?: return@setOnClickListener
            addManual(input.first, input.second)
            dialog.dismiss()
        }
    }

    private fun updateSameAsYesterday() {
        binding.sameAsYesterdayButton.text = getString(R.string.food_same_as_yesterday, mealType.label(this@FoodPickerActivity))
    }

    private fun copyYesterday() {
        val owner = ownerId ?: return
        val type = mealType
        lifecycleScope.launch {
            val count = DietRepository.of(applicationContext).copyMeal(owner, RecordDates.plusDays(date, -1), date, type)
            val message = if (count == 0) getString(R.string.food_same_as_yesterday_none, type.label(this@FoodPickerActivity))
            else getString(R.string.food_same_as_yesterday_done, type.label(this@FoodPickerActivity), count)
            Toast.makeText(applicationContext, message, Toast.LENGTH_SHORT).show()
            if (count > 0) loadRecent()
        }
    }

    /** 목록 한 줄 */
    sealed class Row {
        data class Header(val title: String) : Row()
        data class Food(val food: FoodCatalog.Food) : Row()
        data class Recent(val item: MealItemEntity) : Row()
    }

    class FoodPickAdapter(private val onClick: (Row) -> Unit) : RecyclerView.Adapter<FoodPickAdapter.Holder>() {
        var rows: List<Row> = emptyList()
            private set

        fun submit(list: List<Row>) {
            rows = list
            notifyDataSetChanged()
        }

        override fun getItemCount() = rows.size

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) =
            Holder(LayoutInflater.from(parent.context).inflate(R.layout.item_food_pick, parent, false))

        override fun onBindViewHolder(holder: Holder, position: Int) = holder.bind(rows[position])

        inner class Holder(view: View) : RecyclerView.ViewHolder(view) {
            private val header: TextView = view.findViewById(R.id.foodHeader)
            private val row: View = view.findViewById(R.id.foodRow)
            private val name: TextView = view.findViewById(R.id.foodName)
            private val serving: TextView = view.findViewById(R.id.foodServing)
            private val kcal: TextView = view.findViewById(R.id.foodKcal)

            fun bind(item: Row) {
                val context = itemView.context
                header.visibility = if (item is Row.Header) View.VISIBLE else View.GONE
                row.visibility = if (item is Row.Header) View.GONE else View.VISIBLE
                row.setOnClickListener { onClick(item) }
                when (item) {
                    is Row.Header -> header.text = item.title
                    is Row.Food -> {
                        name.text = item.food.name(name.context)
                        serving.text = "${item.food.serving(name.context)} · ${item.food.group(name.context)}"
                        kcal.text = context.getString(R.string.diet_kcal, formatKcal(item.food.kcal))
                    }
                    is Row.Recent -> {
                        name.text = FoodCatalog.get(name.context).itemName(name.context, item.item.foodCode, item.item.name)
                        serving.text = Servings.label(serving.context, item.item.servings)
                        kcal.text = context.getString(R.string.diet_kcal, formatKcal(item.item.kcal))
                    }
                }
            }
        }
    }

    companion object {
        private const val EXTRA_DATE = "date"
        private const val EXTRA_MEAL_TYPE = "meal_type"
        private const val STATE_MEAL = "meal_type"
        private val DATE = Regex("""\d{4}-\d{2}-\d{2}""")

        private val RADIO_IDS = mapOf(
            MealType.BREAKFAST to R.id.mealTypeBreakfast,
            MealType.LUNCH to R.id.mealTypeLunch,
            MealType.DINNER to R.id.mealTypeDinner,
            MealType.SNACK to R.id.mealTypeSnack,
        )

        fun newIntent(context: Context, date: String, mealType: MealType): Intent =
            Intent(context, FoodPickerActivity::class.java)
                .putExtra(EXTRA_DATE, date)
                .putExtra(EXTRA_MEAL_TYPE, mealType.name)
    }
}
