package com.example.myapplication01

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.MealType
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.diet.Servings
import com.example.myapplication01.reminder.MealReminder
import com.example.myapplication01.reminder.PlanReminder
import com.example.myapplication01.reminder.WorkoutReminder
import com.example.myapplication01.ui.calendar.DisplayDates
import com.example.myapplication01.ui.calendar.YearMonth
import com.example.myapplication01.ui.exercise.ExerciseHistory
import com.example.myapplication01.ui.exercise.PersonalBest
import com.example.myapplication01.ui.exercise.WorkoutInputs
import org.junit.Assert.assertEquals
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
}
