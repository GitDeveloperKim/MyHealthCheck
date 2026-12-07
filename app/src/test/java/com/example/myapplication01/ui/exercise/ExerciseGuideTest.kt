package com.example.myapplication01.ui.exercise

import android.content.Context
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.db.DefaultExercises
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.WorkoutRecordEntity
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.ui.body.BodyLoadView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.net.URLDecoder

/** 운동 설명: 영상 링크 · 내 기록 요약 · 기본 운동 설명 · 주요 부위 강조 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExerciseGuideTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()

    // ---------- 영상 링크 ----------

    @Test
    fun 기본은_깨지지_않는_유튜브_검색링크() {
        val url = VideoLinks.searchUrl(context.getString(com.example.myapplication01.R.string.video_search_query, "벤치프레스"))

        assertTrue(url.startsWith("https://www.youtube.com/results?search_query="))
        assertEquals("벤치프레스 운동 자세", URLDecoder.decode(url.substringAfter("search_query="), "UTF-8"))
    }

    @Test
    fun 링크_확인() {
        assertEquals(VideoLinks.Result.Empty, VideoLinks.normalize("   "))
        assertEquals(VideoLinks.Result.Empty, VideoLinks.normalize(null))
        assertEquals(VideoLinks.Result.Valid("https://youtu.be/abc"), VideoLinks.normalize("  https://youtu.be/abc "))
        assertEquals(VideoLinks.Result.Valid("http://example.com/v"), VideoLinks.normalize("http://example.com/v"))
        // 주소창처럼 앞부분 없이 넣어도 https 로
        assertEquals(VideoLinks.Result.Valid("https://youtu.be/abc"), VideoLinks.normalize("youtu.be/abc"))
        // 다른 앱을 여는 주소 · 이상한 주소는 막는다
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("intent://scan#Intent;end"))
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("file:///sdcard/a.mp4"))
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("javascript:alert(1)"))
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("https://you tube.com"))
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("https://localhost"))
        assertEquals(VideoLinks.Result.Invalid, VideoLinks.normalize("https://youtu.be/" + "a".repeat(400)))
    }

    @Test
    fun 넣은_링크가_있으면_그것_없거나_잘못되면_검색() {
        assertEquals("https://youtu.be/abc", VideoLinks.urlToOpen("스쿼트", "https://youtu.be/abc"))
        assertEquals(VideoLinks.searchUrl("스쿼트"), VideoLinks.urlToOpen("스쿼트", null))
        assertEquals(VideoLinks.searchUrl("스쿼트"), VideoLinks.urlToOpen("스쿼트", "intent://x"))
    }

    // ---------- 내 기록 ----------

    private fun record(date: String, started: Long, sets: Int = 3, reps: Int = 10) = WorkoutRecordEntity(
        ownerId = "a", exerciseId = 1, exerciseName = "벤치프레스", category = ExerciseCategory.CHEST, date = date,
        startedAt = started, finishedAt = started + 1, sets = sets, reps = reps, exerciseMs = 1L, restMs = 1L,
    )

    @Test
    fun 내기록_요약() {
        assertNull(ExerciseHistory.summary(context, emptyList(), "2026-12-15"))
        val records = listOf(record("2026-12-01", 1), record("2026-12-12", 3, sets = 4, reps = 8), record("2026-12-01", 2))

        assertEquals("마지막: 12/12 (3일 전) · 지금까지 2일 · 최근 4세트 × 8회", ExerciseHistory.summary(context, records, "2026-12-15"))
        assertEquals("마지막: 12/12 (오늘) · 지금까지 2일 · 최근 4세트 × 8회", ExerciseHistory.summary(context, records, "2026-12-12"))
        assertEquals("마지막: 12/12 (어제) · 지금까지 2일 · 최근 4세트 × 8회", ExerciseHistory.summary(context, records, "2026-12-13"))
    }

    // ---------- 기본 운동 설명 ----------

    @Test
    fun 기본운동_11개_모두_3단계_설명과_주의할점이_있다() {
        DefaultExercises.all.forEach { e ->
            val guide = DefaultExerciseGuides.forName(context, e.name)
            assertNotNull(e.name, guide)
            assertEquals(e.name, 3, guide!!.steps.size)
            assertTrue(e.name, guide.steps.all { it.text.isNotBlank() })
            assertTrue(e.name, guide.cautions.isNotEmpty())
        }
        assertNull(DefaultExerciseGuides.forName(context, "레그프레스"))
    }

    @Test
    fun 한국어에서는_기본운동_이름과_설명이_DB_값_그대로() {
        DefaultExercises.all.forEach { e ->
            assertEquals(e.name, DefaultExerciseGuides.displayName(context, e.name))
            assertEquals(e.description, DefaultExerciseGuides.displayDescription(context, e))
        }
        assertEquals("레그프레스", DefaultExerciseGuides.displayName(context, "레그프레스"))
    }

    @Test
    fun 벤치프레스는_견본_일러스트_3장() {
        val images = DefaultExerciseGuides.forName(context, "벤치프레스")!!.steps.map { it.imageRes }

        assertEquals(listOf(R.drawable.guide_bench_press_1, R.drawable.guide_bench_press_2, R.drawable.guide_bench_press_3), images)
        images.forEach { assertNotNull(ContextCompat.getDrawable(context, it!!)) }
    }

    // ---------- 주요 부위 강조 ----------

    @Test
    fun 주요부위_강조색() {
        val view = BodyLoadView(context).apply { highlight = setOf(ExerciseCategory.LEG) }

        assertEquals(mapOf(ExerciseCategory.LEG to (R.color.exercise_highlight to BodyLoadView.FILL_ALPHA)), view.paints())

        view.loads = mapOf(ExerciseCategory.LEG to LoadLevel.RED) // 부하 색이 함께 있으면 부하 색
        assertEquals(R.color.load_red, view.paints()[ExerciseCategory.LEG]!!.first)
    }
}
