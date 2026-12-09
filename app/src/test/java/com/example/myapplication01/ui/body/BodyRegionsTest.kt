package com.example.myapplication01.ui.body

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.data.db.ExerciseCategory.ABS
import com.example.myapplication01.data.db.ExerciseCategory.ARM
import com.example.myapplication01.data.db.ExerciseCategory.BACK
import com.example.myapplication01.data.db.ExerciseCategory.CHEST
import com.example.myapplication01.data.db.ExerciseCategory.LEG
import com.example.myapplication01.data.load.LoadLevel
import com.example.myapplication01.ui.body.BodyRegions.Side
import com.example.myapplication01.vo.Sex
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** 7단계: 전신 앞 · 뒤 그림의 부위 영역과 색 칠하기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BodyRegionsTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val sexes = listOf(Sex.MALE, Sex.FEMALE)

    @Test
    fun 앞모습은_가슴_배_팔_다리_뒷모습은_등_팔_다리() {
        for (sex in sexes) {
            assertEquals(setOf(CHEST, ABS, ARM, LEG), BodyRegions.forSex(sex, Side.FRONT).regions.keys)
            assertEquals(setOf(BACK, ARM, LEG), BodyRegions.forSex(sex, Side.BACK).regions.keys)
        }
    }

    @Test
    fun 앞뒤를_합치면_다섯_부위_모두_칠할수_있다() {
        for (sex in listOf(Sex.MALE, Sex.FEMALE, null)) {
            assertEquals(ExerciseCategory.BODY_PARTS.toSet(), BodyRegions.drawable(sex)) // 유산소는 몸 부위가 아님
        }
    }

    @Test
    fun 성별과_앞뒤에_맞는_그림() {
        assertEquals(R.drawable.male_front, BodyRegions.forSex(Sex.MALE, Side.FRONT).imageRes)
        assertEquals(R.drawable.male_rear, BodyRegions.forSex(Sex.MALE, Side.BACK).imageRes)
        assertEquals(R.drawable.female_front, BodyRegions.forSex(Sex.FEMALE, Side.FRONT).imageRes)
        assertEquals(R.drawable.female_rear, BodyRegions.forSex(Sex.FEMALE, Side.BACK).imageRes)
        // 성별을 아직 입력하지 않았으면 기본(남성) 그림
        assertEquals(R.drawable.male_front, BodyRegions.forSex(null).imageRes)
        assertEquals(R.drawable.male_rear, BodyRegions.forSex(null, Side.BACK).imageRes)
    }

    @Test
    fun 영역_좌표는_그림_안쪽_비율() {
        for (sex in sexes) for (side in Side.entries) {
            BodyRegions.forSex(sex, side).regions.values.flatten().forEach { polygon ->
                assertEquals(0, polygon.points.size % 2)
                assertTrue(polygon.points.size >= 6)
                assertTrue(polygon.points.all { it in 0f..1f })
            }
        }
    }

    @Test
    fun 팔은_양쪽_대칭() {
        for (sex in sexes) for (side in Side.entries) {
            val (left, right) = BodyRegions.forSex(sex, side).regions.getValue(ARM)
            for (i in left.points.indices step 2) {
                assertEquals(1f - left.points[i], right.points[i], 1e-6f)
                assertEquals(left.points[i + 1], right.points[i + 1], 1e-6f)
            }
        }
    }

    // ---------- 실제로 그려 보기 ----------

    /** 그림 원래 크기(1:1)로 그린 결과 */
    private fun render(sex: Sex, side: Side, loads: Map<ExerciseCategory, LoadLevel>, today: Set<ExerciseCategory> = emptySet()): Bitmap {
        val view = BodyLoadView(context).apply {
            this.side = side
            this.sex = sex
            this.loads = loads
            this.trainedToday = today
        }
        val d = view.drawable
        val w = d.intrinsicWidth
        val h = d.intrinsicHeight
        view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, w, h)
        return Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
    }

    private fun isRedder(painted: Int, plain: Int) =
        Color.red(painted) - Color.blue(painted) > Color.red(plain) - Color.blue(plain) + 20 ||
            Color.red(painted) > Color.red(plain) + 20

    @Test
    fun 그림은_배경이_투명하다_워터마크_배경_제거() {
        for (sex in sexes) for (side in Side.entries) {
            val bitmap = render(sex, side, emptyMap())
            // 네 모서리와 오른쪽 아래(워터마크가 있던 자리)는 투명
            listOf(0 to 0, bitmap.width - 1 to 0, 0 to bitmap.height - 1, bitmap.width - 1 to bitmap.height - 1, bitmap.width - 3 to bitmap.height - 60)
                .forEach { (x, y) -> assertEquals("$sex $side ($x,$y)", 0, Color.alpha(bitmap.getPixel(x, y))) }
            // 가운데 몸통은 불투명
            assertEquals("$sex $side", 255, Color.alpha(bitmap.getPixel(bitmap.width / 2, bitmap.height / 3)))
        }
    }

    @Test
    fun 등_빨강은_뒷모습_등에만_칠해지고_배경은_그대로_투명() {
        for (sex in sexes) {
            val plain = render(sex, Side.BACK, emptyMap())
            val painted = render(sex, Side.BACK, mapOf(BACK to LoadLevel.RED))
            val back = plain.width / 2 to plain.height / 4     // 등 가운데
            val leg = plain.width / 3 to (plain.height * 0.75).toInt()

            assertTrue("$sex 등", isRedder(painted.getPixel(back.first, back.second), plain.getPixel(back.first, back.second)))
            assertEquals("$sex 다리는 그대로", plain.getPixel(leg.first, leg.second), painted.getPixel(leg.first, leg.second))
            assertEquals("$sex 배경", 0, Color.alpha(painted.getPixel(0, 0)))
        }
    }

    @Test
    fun 다리는_앞뒤_모두_칠해진다() {
        for (sex in sexes) for (side in Side.entries) {
            val plain = render(sex, side, emptyMap())
            val painted = render(sex, side, mapOf(LEG to LoadLevel.RED))
            // 왼쪽 다리 무릎 근처: 가로로 훑어 그림이 있는 픽셀 하나를 고른다
            val y = (plain.height * 0.72).toInt()
            val x = (0 until plain.width / 2).first { Color.alpha(plain.getPixel(it, y)) == 255 && Color.red(plain.getPixel(it, y)) > 150 }
            assertTrue("$sex $side", isRedder(painted.getPixel(x, y), plain.getPixel(x, y)))
        }
    }

    @Test
    fun 앞모습에는_등을_칠하지_않는다() {
        for (sex in sexes) {
            val plain = render(sex, Side.FRONT, emptyMap())
            val painted = render(sex, Side.FRONT, mapOf(BACK to LoadLevel.RED))
            assertTrue(plain.sameAs(painted))
        }
    }

    /** 밝기 (0~255) */
    private fun lightness(c: Int) = (Color.red(c) * 299 + Color.green(c) * 587 + Color.blue(c) * 114) / 1000

    @Test
    fun 오늘_운동한_부위는_연한_베이지로_칠해진다() {
        val x: Int
        val y: Int
        val plain = render(Sex.MALE, Side.BACK, emptyMap())
        val today = render(Sex.MALE, Side.BACK, emptyMap(), today = setOf(BACK))
        x = plain.width / 2
        y = plain.height / 4
        // 주황 피부 위에 베이지를 덧칠하면 더 밝아진다
        assertTrue(lightness(today.getPixel(x, y)) > lightness(plain.getPixel(x, y)) + 15)
        assertEquals("배경", 0, Color.alpha(today.getPixel(0, 0)))
        // 여성 그림에서도 칠해진다 (그림과 달라짐)
        val femalePlain = render(Sex.FEMALE, Side.BACK, emptyMap())
        val femaleToday = render(Sex.FEMALE, Side.BACK, emptyMap(), today = setOf(LEG))
        assertTrue(!femalePlain.sameAs(femaleToday))
    }

    @Test
    fun 오늘_베이지는_노랑보다_연하다() {
        val today = context.getColor(R.color.load_today)
        val yellow = context.getColor(R.color.load_yellow)
        assertTrue(lightness(today) > lightness(yellow))
        // 노랑보다 채도가 낮다 (가장 밝은 값과 가장 어두운 값의 차이)
        fun chroma(c: Int) = maxOf(Color.red(c), Color.green(c), Color.blue(c)) - minOf(Color.red(c), Color.green(c), Color.blue(c))
        assertTrue(chroma(today) < chroma(yellow))
        val view = BodyLoadView(context).apply {
            loads = mapOf(CHEST to LoadLevel.YELLOW)
            trainedToday = setOf(LEG)
        }
        assertEquals(R.color.load_today to BodyLoadView.TODAY_ALPHA, view.paints()[LEG])
        assertEquals(R.color.load_yellow to BodyLoadView.FILL_ALPHA, view.paints()[CHEST])
    }

    @Test
    fun 덧칠을_끄면_그림만_보인다() {
        for (sex in sexes) for (side in Side.entries) {
            val plain = render(sex, side, emptyMap())
            val view = BodyLoadView(context).apply {
                this.side = side
                this.sex = sex
                loads = ExerciseCategory.entries.associateWith { LoadLevel.RED }
                trainedToday = ExerciseCategory.entries.toSet()
                colorsEnabled = false
            }
            assertTrue(view.paints().isEmpty())
            val w = plain.width
            val h = plain.height
            view.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY))
            view.layout(0, 0, w, h)
            val off = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            assertTrue("$sex $side", plain.sameAs(off))

            view.colorsEnabled = true // 다시 켜면 칠해진다
            val on = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { view.draw(Canvas(it)) }
            assertTrue("$sex $side", !plain.sameAs(on))
        }
    }

    @Test
    fun 부하_색이_있으면_오늘_색보다_부하_색이_우선() {
        val loadOnly = render(Sex.MALE, Side.BACK, mapOf(BACK to LoadLevel.RED))
        val both = render(Sex.MALE, Side.BACK, mapOf(BACK to LoadLevel.RED), today = setOf(BACK))
        assertTrue(loadOnly.sameAs(both))
    }

    @Test
    fun 앞뒤를_바꾸면_그림도_바뀐다() {
        val view = BodyLoadView(context)
        view.sex = Sex.FEMALE
        assertEquals(R.drawable.female_front, shadowOf(view.drawable).createdFromResId)
        view.side = Side.BACK
        assertEquals(R.drawable.female_rear, shadowOf(view.drawable).createdFromResId)
    }
}
