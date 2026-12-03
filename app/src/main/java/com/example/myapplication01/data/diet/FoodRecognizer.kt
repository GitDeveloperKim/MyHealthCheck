package com.example.myapplication01.data.diet

import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import org.json.JSONObject
import org.tensorflow.lite.DataType
import org.tensorflow.lite.Interpreter
import java.io.Closeable
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel
import kotlin.math.min

/**
 * 사진으로 음식 알아보기 (README 2차 기획 D-3) — 모델 호출은 이 파일에만 있다.
 *
 * 흐름: 사진 → [FoodClassifier] (TFLite 모델, 기기 안에서 실행) → 라벨별 확률
 *      → assets/food_model/label_map.json 으로 라벨을 음식 목록(foods_kr.json) 코드에 연결
 *      → 같은 음식으로 가는 라벨 확률을 더해 **상위 3개 후보** ([FoodRecognizer.recognize]).
 * 사진은 기기 밖으로 나가지 않는다 (서버 · 인터넷 사용 안 함).
 *
 * 지금 모델(임시): Google AIY Food V1 (MobileNet V1, Apache 2.0, 약 2,000가지 요리 · 한식 일부).
 * 직접 학습한 한식 모델로 바꿀 때는 assets/food_model 의 세 파일만 바꾸면 된다 (README "직접 학습한 모델로 바꾸기").
 */
interface FoodClassifier : Closeable {
    /** 모델 출력 순서대로의 라벨 이름 */
    val labels: List<String>

    /** 사진 → 라벨별 확률 (0~1, labels 와 같은 길이) */
    fun classify(bitmap: Bitmap): FloatArray

    override fun close() = Unit
}

/**
 * TFLite 모델 실행.
 * - 입력: 1 × N × N × 3 RGB. 모델의 입력 형식을 읽어 맞춘다.
 *   - UINT8: 0~255 그대로 (지금 모델: 192 × 192)
 *   - FLOAT32: label_map.json 의 "float_input_range" (기본 [0, 1]) 로 바꿔 넣는다
 * - 출력: 1 × 라벨 수. UINT8 · INT8 이면 (값 - zeroPoint) × scale 로 확률로 바꾼다.
 * 사진은 가운데를 정사각형으로 잘라 N × N 으로 줄인다 (모델이 "음식이 가운데 잘 잘린 사진"을 가정).
 */
class TfliteFoodClassifier(
    private val interpreter: Interpreter,
    override val labels: List<String>,
    private val floatRange: Pair<Float, Float> = 0f to 1f,
) : FoodClassifier {

    private val inputTensor = interpreter.getInputTensor(0)
    private val outputTensor = interpreter.getOutputTensor(0)
    val inputSize: Int = inputTensor.shape()[1]

    init {
        require(outputTensor.shape().last() == labels.size) {
            "라벨 수(${labels.size})가 모델 출력(${outputTensor.shape().last()})과 다릅니다"
        }
    }

    @Synchronized
    override fun classify(bitmap: Bitmap): FloatArray {
        val input = toInput(bitmap, inputSize, inputTensor.dataType(), floatRange)
        val out = ByteBuffer.allocateDirect(outputTensor.numBytes()).order(ByteOrder.nativeOrder())
        interpreter.run(input, out)
        out.rewind()
        val q = outputTensor.quantizationParams()
        return FloatArray(labels.size) {
            when (outputTensor.dataType()) {
                DataType.FLOAT32 -> out.float
                DataType.UINT8 -> ((out.get().toInt() and 0xFF) - q.zeroPoint) * q.scale
                DataType.INT8 -> (out.get().toInt() - q.zeroPoint) * q.scale
                else -> error("지원하지 않는 출력 형식: ${outputTensor.dataType()}")
            }
        }
    }

    @Synchronized
    override fun close() = interpreter.close()

    companion object {
        /** 가운데 정사각형 → size × size, RGB 순서로 모델 입력 버퍼를 만든다 */
        fun toInput(bitmap: Bitmap, size: Int, type: DataType, floatRange: Pair<Float, Float> = 0f to 1f): ByteBuffer {
            val square = centerSquare(bitmap)
            val scaled = Bitmap.createScaledBitmap(square, size, size, true)
            val pixels = IntArray(size * size)
            scaled.getPixels(pixels, 0, size, 0, 0, size, size)
            val bytesPerChannel = if (type == DataType.FLOAT32) 4 else 1
            val buffer = ByteBuffer.allocateDirect(size * size * 3 * bytesPerChannel).order(ByteOrder.nativeOrder())
            val (lo, hi) = floatRange
            for (p in pixels) {
                val rgb = intArrayOf((p shr 16) and 0xFF, (p shr 8) and 0xFF, p and 0xFF)
                for (c in rgb) {
                    when (type) {
                        DataType.FLOAT32 -> buffer.putFloat(lo + (hi - lo) * c / 255f)
                        DataType.UINT8 -> buffer.put(c.toByte())
                        DataType.INT8 -> buffer.put((c - 128).toByte())
                        else -> error("지원하지 않는 입력 형식: $type")
                    }
                }
            }
            buffer.rewind()
            if (scaled !== square && scaled !== bitmap) scaled.recycle()
            if (square !== bitmap) square.recycle()
            return buffer
        }

        fun centerSquare(bitmap: Bitmap): Bitmap {
            val side = min(bitmap.width, bitmap.height)
            if (bitmap.width == bitmap.height) return bitmap
            return Bitmap.createBitmap(bitmap, (bitmap.width - side) / 2, (bitmap.height - side) / 2, side, side)
        }
    }
}

/** 모델 결과 → 음식 목록의 후보 */
class FoodRecognizer(
    private val classifier: FoodClassifier,
    /** 모델 라벨 → 음식 코드들 (label_map.json) */
    private val labelMap: Map<String, List<String>>,
    private val catalog: FoodCatalog,
) : Closeable {

    data class Candidate(val food: FoodCatalog.Food, val confidence: Float)

    data class Result(val candidates: List<Candidate>) {
        /** 첫 후보가 [SURE] 이상이면 "자신 있음" */
        val sure: Boolean get() = (candidates.firstOrNull()?.confidence ?: 0f) >= SURE
    }

    fun recognize(bitmap: Bitmap): Result = Result(candidates(classifier.classify(bitmap), classifier.labels, labelMap, catalog))

    override fun close() = classifier.close()

    companion object {
        private const val TAG = "FoodRecognizer"
        const val DIR = "food_model"
        const val MAP_ASSET = "$DIR/label_map.json"

        /** 후보 최대 개수 */
        const val MAX_CANDIDATES = 3
        /** 이보다 낮은 후보는 보여주지 않는다 */
        const val MIN_CONFIDENCE = 0.05f
        /** 첫 후보가 이 이상이면 "자신 있음" (아니면 "확실하지 않아요" 표시) */
        const val SURE = 0.3f

        /**
         * 라벨별 확률 → 음식 후보 (확률 높은 순, 최대 3개).
         * 같은 음식으로 가는 라벨(김치 · 백김치 · 나박김치 → 배추김치)은 더하고, 한 라벨이 여러 음식이면(냉면 → 물냉면 · 비빔냉면) 각각 같은 값.
         * 음식 목록에 없는 라벨 · 코드는 무시한다.
         */
        fun candidates(
            probabilities: FloatArray,
            labels: List<String>,
            labelMap: Map<String, List<String>>,
            catalog: FoodCatalog,
        ): List<Candidate> {
            val byCode = LinkedHashMap<String, Float>()
            labels.forEachIndexed { i, label ->
                val p = probabilities.getOrNull(i) ?: return@forEachIndexed
                if (p <= 0f) return@forEachIndexed
                labelMap[label]?.forEach { code -> byCode[code] = (byCode[code] ?: 0f) + p }
            }
            return byCode.mapNotNull { (code, p) -> catalog.byCode(code)?.let { Candidate(it, p.coerceAtMost(1f)) } }
                .filter { it.confidence >= MIN_CONFIDENCE }
                .sortedByDescending { it.confidence }
                .take(MAX_CANDIDATES)
        }

        fun parseLabelMap(json: String): Map<String, List<String>> {
            val map = JSONObject(json).getJSONObject("map")
            return map.keys().asSequence().associateWith { key ->
                val codes = map.getJSONArray(key)
                (0 until codes.length()).map { codes.getString(it) }
            }
        }

        /** 앱에 모델이 들어 있는지 (파일만 확인, 불러오지는 않음) */
        fun hasModel(context: Context): Boolean = runCatching { context.assets.open(MAP_ASSET).close() }.isSuccess

        @Volatile
        private var instance: FoodRecognizer? = null
        @Volatile
        private var failed = false
        @Volatile
        private var testInstance: FoodRecognizer? = null
        @Volatile
        private var useTestInstance = false

        /**
         * 모델을 불러온다 (처음 한 번, 수십 ms). 모델이 없거나 불러오지 못하면 null.
         * 백그라운드 스레드에서 부른다.
         */
        fun get(context: Context): FoodRecognizer? {
            if (useTestInstance) return testInstance
            instance?.let { return it }
            if (failed) return null
            return synchronized(this) {
                instance ?: load(context.applicationContext).also { if (it == null) failed = true else instance = it }
            }
        }

        private fun load(context: Context): FoodRecognizer? = try {
            val config = JSONObject(context.assets.open(MAP_ASSET).use { it.readBytes().toString(Charsets.UTF_8) })
            val labels = context.assets.open("$DIR/${config.getString("labels")}").bufferedReader(Charsets.UTF_8).readLines()
            val range = config.optJSONArray("float_input_range")?.let { it.getDouble(0).toFloat() to it.getDouble(1).toFloat() } ?: (0f to 1f)
            val model = context.assets.openFd("$DIR/${config.getString("model")}").use { fd ->
                FileInputStream(fd.fileDescriptor).channel.use { ch ->
                    ch.map(FileChannel.MapMode.READ_ONLY, fd.startOffset, fd.declaredLength)
                }
            }
            val interpreter = Interpreter(model, Interpreter.Options().setNumThreads(2))
            FoodRecognizer(
                TfliteFoodClassifier(interpreter, labels, range),
                parseLabelMap(config.toString()),
                FoodCatalog.get(context),
            )
        } catch (t: Throwable) { // 모델 파일 없음 · 깨짐 · 기기에서 TFLite 를 못 씀 → 사진 인식만 끈다
            Log.w(TAG, "음식 인식 모델을 불러오지 못했습니다", t)
            null
        }

        /** 테스트: 가짜 모델로 바꾸기 (null 을 넣으면 "모델 없음"). [resetForTesting] 으로 되돌린다 */
        fun setInstanceForTesting(recognizer: FoodRecognizer?) {
            testInstance = recognizer
            useTestInstance = true
        }

        fun resetForTesting() {
            testInstance = null
            useTestInstance = false
        }
    }
}
