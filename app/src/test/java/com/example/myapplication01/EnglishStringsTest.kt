package com.example.myapplication01

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.diet.FoodCatalog
import com.example.myapplication01.data.diet.Servings
import com.example.myapplication01.data.db.DefaultExercises
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.reminder.PlanReminder
import com.example.myapplication01.reminder.WorkoutReminder
import com.example.myapplication01.ui.calendar.DisplayDates
import com.example.myapplication01.ui.calendar.YearMonth
import com.example.myapplication01.ui.exercise.DefaultExerciseGuides
import com.example.myapplication01.ui.exercise.ExerciseHistory
import com.example.myapplication01.ui.exercise.PersonalBest
import com.example.myapplication01.ui.exercise.WorkoutInputs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/** 기기 언어가 영어일 때 코드에서 만드는 문구 (values-en) */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "en")
class EnglishStringsTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    private fun record(date: String, sets: Int = 3, reps: Int = 10, weightKg: Double? = 60.0) = WorkoutRecordEntity(
        ownerId = "o", exerciseId = 1, exerciseName = "Bench press", category = ExerciseCategory.CHEST, date = date,
        startedAt = 1, finishedAt = 2, sets = sets, reps = reps, exerciseMs = 360_000, restMs = 0, weightKg = weightKg,
    )

    @Test
    fun 부위_끼니_이름() {
        assertEquals("Chest", ExerciseCategory.CHEST.label(context))
        assertEquals("Cardio", ExerciseCategory.CARDIO.label(context))
        assertEquals("Lunch", MealType.LUNCH.label(context))
    }

    @Test
    fun 세트_횟수_인분() {
        assertEquals("3 sets × 10 reps", WorkoutInputs.setsReps(context, 3, 10))
        assertEquals("30 min", WorkoutInputs.minutes(context, 30))
        assertEquals(
            listOf("½ serving", "1 serving", "1½ servings", "2 servings"),
            Servings.CHOICES.map { Servings.label(context, it) },
        )
    }

    @Test
    fun 알림_문구에는_조사가_붙지_않는다() {
        assertEquals(
            "It's been 3 days since your last workout. How about Bench press today?",
            WorkoutReminder.message(context, 3, "Bench press"),
        )
        assertEquals(
            "It's been 1 day since your last workout. How about a light workout today?",
            WorkoutReminder.message(context, 1, null),
        )
        assertEquals("Had your Dinner?", MealReminder.title(context, MealType.DINNER))
        assertEquals("1 workout planned today", PlanReminder.title(context, 1))
        assertEquals("2 workouts planned today", PlanReminder.title(context, 2))
    }

    @Test
    fun 내_기록과_최고_기록() {
        val records = listOf(record("2026-12-12"), record("2026-12-10", weightKg = 50.0))
        assertEquals(
            "Last: 12/12 (3 days ago) · 2 days so far · latest 3 sets × 10 reps · 60kg",
            ExerciseHistory.summary(context, records, "2026-12-15"),
        )
        assertEquals("Best: 60kg × 10 reps · volume 1,800kg", PersonalBest.summary(context, records))
    }

    @Test
    fun 날짜_요일_시각은_언어_형식을_따른다() {
        assertEquals("December 2026", YearMonth(2026, 12).title(Locale.ENGLISH))
        assertEquals("2026년 12월", YearMonth(2026, 12).title(Locale.KOREAN))
        assertEquals("Thu, Dec 10", DisplayDates.monthDayWeekday("2026-12-10", Locale.ENGLISH))
        assertEquals("12월 10일 (목)", DisplayDates.monthDayWeekday("2026-12-10", Locale.KOREAN))
        assertEquals("8:00 PM", DisplayDates.time(20, 0, Locale.ENGLISH))
        assertEquals("오후 8:00", DisplayDates.time(20, 0, Locale.KOREAN))
        assertEquals("Sun", DisplayDates.shortWeekdays(Locale.ENGLISH).first())
        assertEquals("일", DisplayDates.shortWeekdays(Locale.KOREAN).first())
    }

    // ---------- 2단계: 기본 운동 · 음식 목록 ----------

    @Test
    fun 기본_운동은_영어_이름_설명_방법() {
        assertEquals("Bench press", DefaultExerciseGuides.displayName(context, "벤치프레스"))
        assertEquals("Indoor cycling", DefaultExerciseGuides.displayName(context, "실내 자전거"))
        // 내 운동은 넣은 이름 그대로
        assertEquals("레그프레스", DefaultExerciseGuides.displayName(context, "레그프레스"))
        val squat = DefaultExercises.all.first { it.name == "스쿼트" }
        assertEquals("Leg exercise", DefaultExerciseGuides.displayDescription(context, squat))
        assertEquals("내 설명", DefaultExerciseGuides.displayDescription(context, squat.copy(ownerId = "o", description = "내 설명")))

        DefaultExercises.all.forEach { e ->
            val guide = DefaultExerciseGuides.forName(context, e.name)!!
            assertTrue(e.name, guide.steps.all { s -> s.text.isNotBlank() && s.text.none { it in '가'..'힣' } })
            assertTrue(e.name, guide.cautions.none { c -> c.any { it in '가'..'힣' } })
        }
        val bench = DefaultExerciseGuides.forName(context, "벤치프레스")!!
        assertEquals(R.drawable.guide_bench_press_1, bench.steps.first().imageRes)
    }

    @Test
    fun 기록의_운동_이름은_화면에서_영어로() {
        assertEquals(
            "It's been 3 days since your last workout. How about Bench press today?",
            WorkoutReminder.message(context, 3, DefaultExerciseGuides.displayName(context, "벤치프레스")),
        )
    }

    @Test
    fun 음식_목록은_영어_이름_1인분_분류() {
        val catalog = FoodCatalog.get(context)
        assertTrue(catalog.foods.all { f -> f.nameEn != null && f.servingEn != null && f.groupEn != null })
        assertTrue(catalog.foods.none { f -> (f.nameEn + f.servingEn + f.groupEn).any { it in '가'..'힣' } })

        val rice = catalog.byCode("F001")!!
        assertEquals("Steamed rice", rice.name(context))
        assertEquals("1 bowl (210g)", rice.serving(context))
        assertEquals("Rice · Porridge", rice.group(context))
        // 기록에는 한국어 이름이 남고 화면에서만 바뀐다. 직접 넣은 음식은 그대로
        assertEquals("Steamed rice", catalog.itemName(context, "F001", "쌀밥"))
        assertEquals("마라탕", catalog.itemName(context, null, "마라탕"))
    }

    @Test
    fun 음식은_영어로도_찾는다() {
        val catalog = FoodCatalog.get(context)
        assertEquals("F104", catalog.search("pizza").first().code)
        assertEquals("F045", catalog.search("kimchi stew").first().code)
        // 한국어 · 초성 검색은 그대로
        assertEquals("F045", catalog.search("ㄱㅊㅉㄱ").first().code)
    }
}
