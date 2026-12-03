package com.example.myapplication01.ui.adapter

import android.app.Activity
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.TextView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.ui.activity.TimerActivity
import com.example.myapplication01.vo.HealthItem
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** 운동 목록 항목: 세트/횟수 입력, 시작 버튼으로 타이머 열기, 항목 클릭으로 상세 열기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HealthAdapterTest {

    private lateinit var activity: Activity
    private lateinit var parent: FrameLayout

    private val squat = HealthItem(R.drawable.ic_muscle_quadriceps_64, "스쿼트", "하체 운동")
    private val pushUp = HealthItem(R.drawable.ic_muscle_chest_64, "푸시업", "가슴 운동")

    @Before
    fun setUp() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.setTheme(R.style.AppTheme)
        parent = FrameLayout(activity)
    }

    private fun createHolder(adapter: HealthAdapter, position: Int): HealthAdapter.ViewHolder =
        adapter.onCreateViewHolder(parent, 0).also { adapter.onBindViewHolder(it, position) }

    private val HealthAdapter.ViewHolder.sets get() = itemView.findViewById<EditText>(R.id.sets_input)
    private val HealthAdapter.ViewHolder.reps get() = itemView.findViewById<EditText>(R.id.reps_input)
    private val HealthAdapter.ViewHolder.start get() = itemView.findViewById<Button>(R.id.start_button)

    @Test
    fun 항목에_이름_설명_기본세트3_횟수10이_표시된다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)

        assertEquals("스쿼트", holder.itemView.findViewById<TextView>(R.id.health_name).text.toString())
        assertEquals("하체 운동", holder.itemView.findViewById<TextView>(R.id.health_description).text.toString())
        assertEquals("3", holder.sets.text.toString())
        assertEquals("10", holder.reps.text.toString())
    }

    @Test
    fun 입력한_세트와_횟수가_항목에_저장된다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)

        holder.sets.setText("5")
        holder.reps.setText("12")

        assertEquals(5, squat.sets)
        assertEquals(12, squat.reps)
    }

    @Test
    fun 뷰가_재사용되면_입력값은_새로_묶인_항목에만_저장된다() {
        val adapter = HealthAdapter(mutableListOf(squat, pushUp))
        val holder = createHolder(adapter, 0)

        adapter.onBindViewHolder(holder, 1)
        holder.sets.setText("7")

        assertEquals(3, squat.sets)
        assertEquals(7, pushUp.sets)
    }

    @Test
    fun 시작버튼을_누르면_운동이름_세트_횟수를_담아_타이머를_연다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)
        holder.sets.setText("4")
        holder.reps.setText("15")

        holder.start.performClick()

        val started = shadowOf(activity).nextStartedActivity
        assertEquals(TimerActivity::class.java.name, started.component?.className)
        val expected = TimerActivity.newIntent(activity, "스쿼트", 4, 15)
        assertEquals(expected.extras?.keySet(), started.extras?.keySet())
        expected.extras!!.keySet().forEach { key ->
            assertEquals(expected.extras!!.get(key), started.extras!!.get(key))
        }
    }

    @Test
    fun 시작버튼은_운동id와_부위도_타이머에_넘긴다() {
        val item = squat.copy(exerciseId = 7, category = ExerciseCategory.LEG)
        val holder = createHolder(HealthAdapter(mutableListOf(item)), 0)

        holder.start.performClick()

        val started = shadowOf(activity).nextStartedActivity
        val expected = TimerActivity.newIntent(activity, "스쿼트", 3, 10, 7, ExerciseCategory.LEG)
        expected.extras!!.keySet().forEach { key ->
            assertEquals(key, expected.extras!!.get(key), started.extras!!.get(key))
        }
    }

    @Test
    fun 세트수가_범위를_벗어나면_오류를_표시하고_타이머를_열지_않는다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)
        holder.sets.setText("0")

        holder.start.performClick()

        assertNull(shadowOf(activity).nextStartedActivity)
        assertEquals(activity.getString(R.string.exercise_count_error, 1, 99), holder.sets.error?.toString())
    }

    @Test
    fun 횟수가_비어있으면_오류를_표시하고_타이머를_열지_않는다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)
        holder.reps.setText("")

        holder.start.performClick()

        assertNull(shadowOf(activity).nextStartedActivity)
        assertEquals(activity.getString(R.string.exercise_count_error, 1, 999), holder.reps.error?.toString())
    }

    @Test
    fun 다시_바인딩하면_이전_오류표시가_지워진다() {
        val adapter = HealthAdapter(mutableListOf(squat))
        val holder = createHolder(adapter, 0)
        holder.sets.setText("0")
        holder.start.performClick()
        assertNotNull(holder.sets.error)

        squat.sets = 3
        adapter.onBindViewHolder(holder, 0)

        assertNull(holder.sets.error)
    }

    @Test
    fun 목록을_새로_받아도_같은운동에_입력한_세트와_횟수는_유지된다() {
        val adapter = HealthAdapter(mutableListOf())
        adapter.submitItems(listOf(squat.copy(exerciseId = 1), pushUp.copy(exerciseId = 2)))
        adapter.healthItems[0].sets = 5
        adapter.healthItems[0].reps = 15

        // DB 가 바뀌어 새 목록이 들어옴 (운동 추가)
        val newSquat = squat.copy(exerciseId = 1)
        val newPushUp = pushUp.copy(exerciseId = 2)
        val added = HealthItem(R.drawable.ic_muscle_abs_64, "크런치", "복근", exerciseId = 3)
        adapter.submitItems(listOf(newSquat, newPushUp, added))

        assertEquals(3, adapter.itemCount)
        assertEquals(5, adapter.healthItems[0].sets)
        assertEquals(15, adapter.healthItems[0].reps)
        assertEquals(3, adapter.healthItems[1].sets)
        assertEquals(3, adapter.healthItems[2].sets)
    }

    @Test
    fun 내가_추가한_운동을_길게_누르면_알려준다() {
        var pressed: HealthItem? = null
        val mine = squat.copy(exerciseId = 9, isCustom = true)
        val adapter = HealthAdapter(mutableListOf(mine)) { pressed = it }
        val holder = adapter.onCreateViewHolder(parent, 0).also { adapter.onBindViewHolder(it, 0) }

        assertTrue(holder.itemView.performLongClick())
        assertEquals(mine, pressed)
        assertEquals(android.view.View.VISIBLE, holder.itemView.findViewById<android.view.View>(R.id.custom_badge).visibility)
    }

    @Test
    fun 내가_추가한_운동은_휴지통_버튼으로_지울수있다() {
        var pressed: HealthItem? = null
        val mine = squat.copy(exerciseId = 9, isCustom = true)
        val adapter = HealthAdapter(mutableListOf(mine)) { pressed = it }
        val holder = adapter.onCreateViewHolder(parent, 0).also { adapter.onBindViewHolder(it, 0) }
        val trash = holder.itemView.findViewById<android.view.View>(R.id.delete_button)

        assertEquals(android.view.View.VISIBLE, trash.visibility)
        trash.performClick()

        assertEquals(mine, pressed)
    }

    @Test
    fun 지우기_동작이_없으면_휴지통도_없다() {
        val adapter = HealthAdapter(mutableListOf(squat.copy(exerciseId = 9, isCustom = true)))
        val holder = adapter.onCreateViewHolder(parent, 0).also { adapter.onBindViewHolder(it, 0) }

        assertEquals(android.view.View.GONE, holder.itemView.findViewById<android.view.View>(R.id.delete_button).visibility)
    }

    @Test
    fun 기본운동은_길게_눌러도_반응하지_않는다() {
        var pressed: HealthItem? = null
        val adapter = HealthAdapter(mutableListOf(squat.copy(exerciseId = 1))) { pressed = it }
        val holder = adapter.onCreateViewHolder(parent, 0).also { adapter.onBindViewHolder(it, 0) }
        parent.addView(holder.itemView) // 반응하지 않으면 Android 가 부모에게 메뉴를 요청하므로 화면에 붙여 둔다

        holder.itemView.performLongClick()

        assertNull(pressed)
        assertEquals(android.view.View.GONE, holder.itemView.findViewById<android.view.View>(R.id.custom_badge).visibility)
        assertEquals(android.view.View.GONE, holder.itemView.findViewById<android.view.View>(R.id.delete_button).visibility)
    }

    @Test
    fun 항목을_누르면_운동설명_요청() {
        var clicked: HealthItem? = null
        val holder = createHolder(HealthAdapter(mutableListOf(squat), onItemClick = { clicked = it }), 0)

        holder.itemView.performClick()

        assertEquals("스쿼트", clicked?.healthName)
    }

    @Test
    fun 누르기_동작이_없으면_아무것도_열지_않는다() {
        val holder = createHolder(HealthAdapter(mutableListOf(squat)), 0)

        holder.itemView.performClick()

        assertNull(shadowOf(activity).nextStartedActivity)
    }
}
