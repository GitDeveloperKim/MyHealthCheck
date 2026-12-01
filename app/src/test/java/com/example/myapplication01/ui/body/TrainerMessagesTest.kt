package com.example.myapplication01.ui.body

import android.graphics.Typeface
import android.text.Spanned
import android.text.style.StyleSpan
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.ABS
import com.example.myapplication01.data.db.ExerciseCategory.ARM
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.ExerciseCategory.LEG
import com.example.myapplication01.data.db.ExerciseEntity
import com.example.myapplication01.data.load.Recommendation
import com.example.myapplication01.vo.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** 부하 요약 · 추천 문구, 그림 부위 영역 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class TrainerMessagesTest {

    private fun ex(name: String, category: ExerciseCategory) = ExerciseEntity(id = 1, name = name, category = category)

    @Test
    fun 받침에_따라_조사가_바뀐다() {
        assertEquals("은", TrainerMessages.topic("가슴"))
        assertEquals("은", TrainerMessages.topic("팔"))
        assertEquals("은", TrainerMessages.topic("등"))
        assertEquals("는", TrainerMessages.topic("다리"))
        assertEquals("는", TrainerMessages.topic("배"))
        assertEquals("를", TrainerMessages.objectParticle("데드리프트"))
        assertEquals("을", TrainerMessages.objectParticle("렛풀다운"))
        assertEquals("를", TrainerMessages.objectParticle("Push-up"))
        assertFalse(TrainerMessages.hasFinalConsonant(""))
    }

    @Test
    fun 부하요약은_연속일수가_긴_부위부터() {
        val text = TrainerMessages.loadSummary(mapOf(CHEST to 2, ARM to 1, LEG to 4, ABS to 0))

        assertEquals("다리 4일 연속 🔴 · 가슴 2일 연속 🟠 · 팔 어제 🟡", text)
    }

    @Test
    fun 어제_운동한_부위가_없으면_요약없음() {
        assertNull(TrainerMessages.loadSummary(mapOf(CHEST to 0)))
    }

    @Test
    fun 추천문구_예시대로() {
        val text = TrainerMessages.recommendation(Recommendation(mapOf(CHEST to 2), ex("데드리프트", ExerciseCategory.BACK)))

        assertEquals("가슴은 2일 연속 운동해서 회복이 필요해요.\n오늘은 데드리프트를 추천합니다.", text.toString())
    }

    @Test
    fun 쉬어야하는_부위가_여러개면_부위마다_조사() {
        val text = TrainerMessages.recommendation(Recommendation(mapOf(LEG to 3, CHEST to 2), ex("렛풀다운", ExerciseCategory.BACK)))

        assertEquals("가슴은 2일 연속, 다리는 3일 연속 운동해서 회복이 필요해요.\n오늘은 렛풀다운을 추천합니다.", text.toString())
    }

    @Test
    fun 쉴_부위가_없으면_추천만() {
        val text = TrainerMessages.recommendation(Recommendation(emptyMap(), ex("크런치", ABS)))

        assertEquals("오늘은 크런치를 추천합니다.", text.toString())
    }

    @Test
    fun 추천할_운동이_없으면_휴식() {
        val text = TrainerMessages.recommendation(Recommendation(mapOf(CHEST to 3), null))

        assertEquals("가슴은 3일 연속 운동해서 회복이 필요해요.\n오늘은 충분히 운동했어요. 푹 쉬세요!", text.toString())
    }

    @Test
    fun 운동이름은_굵게() {
        val text = TrainerMessages.recommendation(Recommendation(emptyMap(), ex("플랭크", ABS))) as Spanned

        val span = text.getSpans(0, text.length, StyleSpan::class.java).single()
        assertEquals(Typeface.BOLD, span.style)
        assertEquals("플랭크", text.subSequence(text.getSpanStart(span), text.getSpanEnd(span)).toString())
    }

    // ---------- 그림 부위 영역 ----------

    @Test
    fun 지금_그림에는_가슴_배_팔만_영역이_있다() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE, null)) {
            assertEquals(setOf(CHEST, ABS, ARM), BodyRegions.drawable(sex))
        }
    }

    @Test
    fun 영역_좌표는_그림_안쪽_비율() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE)) {
            BodyRegions.forSex(sex).regions.values.flatten().forEach { polygon ->
                assertEquals(0, polygon.points.size % 2)
                assertTrue(polygon.points.size >= 6)
                assertTrue(polygon.points.all { it in 0f..1f })
            }
        }
    }

    @Test
    fun 팔은_양쪽_대칭() {
        val (left, right) = BodyRegions.forSex(Sex.MALE).regions.getValue(ARM)
        for (i in left.points.indices step 2) {
            assertEquals(1f - left.points[i], right.points[i], 1e-6f)
            assertEquals(left.points[i + 1], right.points[i + 1], 1e-6f)
        }
    }
}
