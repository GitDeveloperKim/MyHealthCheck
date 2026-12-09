package com.example.myapplication01.data.diet

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.tensorflow.lite.DataType

/** 2차 8단계: 사진으로 음식 알아보기 — 모델 결과 → 음식 후보, 모델 파일 · 라벨 연결 확인, 입력 만들기 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class FoodRecognizerTest {

    private val context get() = ApplicationProvider.getApplicationContext<Context>()
    private val catalog get() = FoodCatalog.get(context)

    private val labels = listOf("__background__", "Bibimbap", "Kimchi", "Baek-kimchi", "Naengmyeon", "Mapo doufu", "Gimbap")
    private val map = mapOf(
        "Bibimbap" to listOf("F006", "F007"),
        "Kimchi" to listOf("F064"),
        "Baek-kimchi" to listOf("F064"),
        "Naengmyeon" to listOf("F030", "F031"),
        "Gimbap" to listOf("F004", "F999"), // 목록에 없는 코드는 무시
    )

    private fun candidates(vararg p: Float) =
        FoodRecognizer.candidates(p, labels, map, catalog).map { it.food.name to Math.round(it.confidence * 100) }

    @Test
    fun 확률_높은_순으로_최대_3개() {
        assertEquals(
            listOf("비빔밥" to 60, "돌솥비빔밥" to 60, "배추김치" to 20),
            candidates(0f, 0.6f, 0.2f, 0f, 0.1f, 0f, 0.1f),
        )
    }

    @Test
    fun 같은_음식으로_가는_라벨은_더한다() {
        assertEquals(listOf("배추김치" to 50), candidates(0.1f, 0f, 0.3f, 0.2f, 0f, 0.4f, 0f))
    }

    @Test
    fun 목록에_없는_라벨과_코드는_무시하고_낮은_확률은_빼다() {
        // Mapo doufu 0.9 는 목록에 없음, 김밥 0.04 는 5% 미만, F999 는 없는 코드
        assertEquals(emptyList<Pair<String, Int>>(), candidates(0f, 0f, 0f, 0f, 0f, 0.9f, 0.04f))
        assertEquals(listOf("김밥" to 10), candidates(0f, 0f, 0f, 0f, 0f, 0.9f, 0.1f))
    }

    @Test
    fun 첫_후보가_30퍼센트_이상이면_자신_있음() {
        fun result(vararg p: Float) = FoodRecognizer.Result(FoodRecognizer.candidates(p, labels, map, catalog))
        assertTrue(result(0f, 0.3f, 0f, 0f, 0f, 0f, 0f).sure)
        assertFalse(result(0f, 0.29f, 0f, 0f, 0f, 0f, 0f).sure)
        assertFalse(result(0f, 0f, 0f, 0f, 0f, 0f, 0f).sure)
    }

    @Test
    fun 인식기는_모델_결과를_후보로_바꾼다() {
        val fake = object : FoodClassifier {
            override val labels = this@FoodRecognizerTest.labels
            override fun classify(bitmap: Bitmap) = floatArrayOf(0f, 0f, 0f, 0f, 0.8f, 0f, 0f)
        }
        val result = FoodRecognizer(fake, map, catalog).recognize(Bitmap.createBitmap(10, 10, Bitmap.Config.ARGB_8888))
        assertEquals(listOf("물냉면", "비빔냉면"), result.candidates.map { it.food.name })
        assertTrue(result.sure)
    }

    // ---------- 앱에 넣은 모델 파일 ----------

    @Test
    fun 라벨_연결표의_라벨과_음식_코드가_모두_있다() {
        val config = context.assets.open(FoodRecognizer.MAP_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
        val labelMap = FoodRecognizer.parseLabelMap(config)
        val json = org.json.JSONObject(config)
        val modelLabels = context.assets.open("food_model/${json.getString("labels")}").bufferedReader().readLines().filter { it.isNotEmpty() }
        assertTrue(modelLabels.size > 1)
        assertTrue(labelMap.isNotEmpty())
        labelMap.forEach { (label, codes) ->
            assertTrue("모델에 없는 라벨: $label", label in modelLabels)
            assertTrue(codes.isNotEmpty())
            codes.forEach { assertTrue("목록에 없는 코드: $label → $it", catalog.byCode(it) != null) }
        }
        assertTrue(FoodRecognizer.hasModel(context))
        assertTrue(context.assets.open("food_model/${json.getString("model")}").use { it.available() > 100_000 })
    }

    /** 지금 넣은 모델(AIY Food V1) 기준. 직접 학습한 모델로 바꾸면 그 모델이 아는 음식으로 고친다 */
    @Test
    fun 자주_먹는_한식이_연결돼_있다() {
        val config = context.assets.open(FoodRecognizer.MAP_ASSET).use { it.readBytes().toString(Charsets.UTF_8) }
        val names = FoodRecognizer.parseLabelMap(config).values.flatten().toSet().mapNotNull { catalog.byCode(it)?.name }
        listOf("비빔밥", "김밥", "김치찌개", "된장찌개", "불고기", "잡채", "삼계탕", "짜장면", "물냉면", "라면", "피자")
            .forEach { assertTrue("연결 안 됨: $it", it in names) }
    }

    // ---------- 모델 입력 ----------

    /** 가로로 긴 사진: 왼쪽 빨강 · 가운데 초록 · 오른쪽 파랑 → 가운데 정사각형(초록)만 */
    private fun stripes(): Bitmap = Bitmap.createBitmap(300, 100, Bitmap.Config.ARGB_8888).apply {
        val c = Canvas(this)
        val paint = Paint()
        paint.color = Color.RED; c.drawRect(0f, 0f, 100f, 100f, paint)
        paint.color = Color.GREEN; c.drawRect(100f, 0f, 200f, 100f, paint)
        paint.color = Color.BLUE; c.drawRect(200f, 0f, 300f, 100f, paint)
    }

    @Test
    fun 입력은_가운데_정사각형을_잘라_RGB_순서로() {
        val buffer = TfliteFoodClassifier.toInput(stripes(), 16, DataType.UINT8)
        assertEquals(16 * 16 * 3, buffer.capacity())
        val px = (0 until 16 * 16).map { i ->
            Triple(buffer.get(i * 3).toInt() and 0xFF, buffer.get(i * 3 + 1).toInt() and 0xFF, buffer.get(i * 3 + 2).toInt() and 0xFF)
        }
        assertTrue(px.all { (r, g, b) -> r < 30 && g > 220 && b < 30 })
    }

    @Test
    fun 실수_입력은_정한_범위로_바꾼다() {
        val white = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.WHITE) }
        val buffer = TfliteFoodClassifier.toInput(white, 4, DataType.FLOAT32, -1f to 1f)
        assertEquals(4 * 4 * 3 * 4, buffer.capacity())
        assertEquals(1f, buffer.getFloat(0), 0.001f)
        val black = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.BLACK) }
        assertEquals(0f, TfliteFoodClassifier.toInput(black, 4, DataType.FLOAT32).getFloat(0), 0.001f)
    }
}
