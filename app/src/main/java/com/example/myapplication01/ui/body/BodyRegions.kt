package com.example.myapplication01.ui.body

import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.vo.Sex

/**
 * 프로필 전신 그림(앞모습 · 뒷모습) 위에 부하를 칠할 부위 영역 (README 기획안 7단계).
 * 좌표는 각 그림의 픽셀 좌표(다각형)를 그림 크기로 나눈 비율(0~1)이다.
 * 실제로 칠할 때는 그림이 있는 픽셀에만 색이 들어가므로(배경은 투명), 영역은 대략적인 경계면 된다.
 *
 * - 앞모습: 가슴 · 배 · 팔 · 다리(반바지 아래)
 * - 뒷모습: 등 · 팔 · 다리(엉덩이 포함 — 엉덩이 운동은 다리로 분류)
 * - 신발 · 목은 칠하지 않는다.
 *
 * 그림: drawable-nodpi/male_front, male_rear, female_front, female_rear (배경 · 워터마크 제거, 사람 크기에 맞춰 자름)
 */
object BodyRegions {

    enum class Side { FRONT, BACK }

    /** 비율 좌표 다각형: [x0, y0, x1, y1, ...] */
    class Polygon(val points: FloatArray)

    data class Body(
        val imageRes: Int,
        val regions: Map<ExerciseCategory, List<Polygon>>,
    )

    fun forSex(sex: Sex?, side: Side = Side.FRONT): Body = when {
        sex == Sex.FEMALE && side == Side.BACK -> FEMALE_BACK
        sex == Sex.FEMALE -> FEMALE_FRONT
        side == Side.BACK -> MALE_BACK
        else -> MALE_FRONT
    }

    /** 앞 · 뒤 그림 중 한 곳이라도 영역이 있는(=칠할 수 있는) 부위 */
    fun drawable(sex: Sex?): Set<ExerciseCategory> =
        Side.entries.flatMap { forSex(sex, it).regions.keys }.toSet()

    // 팔 안쪽 경계와 몸통(가슴 · 배 · 등) 바깥쪽 경계는 같은 점을 써서 색이 겹치지 않게 한다 (어깨 삼각근은 팔에 포함)

    // ---------- male_front.png (598 × 1135) ----------

    private val MALE_FRONT = run {
        val w = 598f; val h = 1135f
        val leftArm = intArrayOf(20, 110, 150, 92, 147, 200, 155, 252, 150, 330, 140, 480, 118, 600, 110, 660, 0, 660, 0, 110)
        Body(
            imageRes = R.drawable.male_front,
            regions = mapOf(
                ExerciseCategory.CHEST to listOf(poly(w, h, 150, 92, 448, 92, 451, 200, 443, 252, 299, 258, 155, 252, 147, 200)),
                ExerciseCategory.ABS to listOf(poly(w, h, 155, 252, 299, 258, 443, 252, 448, 330, 458, 440, 140, 440, 150, 330)),
                ExerciseCategory.ARM to listOf(poly(w, h, *leftArm), poly(w, h, *mirror(leftArm, 598))),
                // 반바지 아랫단부터 신발 위까지
                ExerciseCategory.LEG to listOf(
                    poly(w, h, 114, 612, 160, 610, 240, 628, 299, 640, 358, 628, 438, 610, 484, 612, 500, 800, 503, 1008, 95, 1008, 98, 800),
                ),
            ),
        )
    }

    // ---------- male_rear.png (578 × 1127) ----------

    private val MALE_BACK = run {
        val w = 578f; val h = 1127f
        val leftArm = intArrayOf(10, 110, 130, 100, 150, 250, 146, 330, 138, 480, 113, 600, 108, 660, 0, 660, 0, 110)
        Body(
            imageRes = R.drawable.male_rear,
            regions = mapOf(
                // 승모근(목 아래)부터 허리띠까지
                ExerciseCategory.BACK to listOf(
                    poly(w, h, 150, 66, 428, 66, 448, 100, 428, 250, 432, 330, 440, 432, 138, 432, 146, 330, 150, 250, 130, 100),
                ),
                ExerciseCategory.ARM to listOf(poly(w, h, *leftArm), poly(w, h, *mirror(leftArm, 578))),
                // 엉덩이(반바지)부터 신발 위까지
                ExerciseCategory.LEG to listOf(
                    poly(w, h, 138, 432, 440, 432, 455, 650, 480, 800, 480, 1018, 98, 1018, 98, 800, 123, 650),
                ),
            ),
        )
    }

    // ---------- female_front.png (409 × 1062) ----------

    private val FEMALE_FRONT = run {
        val w = 409f; val h = 1062f
        val leftArm = intArrayOf(20, 90, 98, 88, 98, 200, 102, 240, 110, 268, 112, 300, 100, 360, 80, 420, 70, 480, 72, 580, 0, 580, 0, 90)
        Body(
            imageRes = R.drawable.female_front,
            regions = mapOf(
                ExerciseCategory.CHEST to listOf(poly(w, h, 98, 88, 311, 88, 311, 200, 307, 240, 299, 268, 110, 268, 102, 240, 98, 200)),
                // 운동복 상의 아래 ~ 반바지 허리 밴드 위
                ExerciseCategory.ABS to listOf(poly(w, h, 110, 268, 299, 268, 297, 300, 309, 360, 100, 360, 112, 300)),
                ExerciseCategory.ARM to listOf(poly(w, h, *leftArm), poly(w, h, *mirror(leftArm, 409))),
                ExerciseCategory.LEG to listOf(poly(w, h, 76, 522, 333, 522, 339, 700, 345, 940, 64, 940, 70, 700)),
            ),
        )
    }

    // ---------- female_rear.png (409 × 1063) ----------

    private val FEMALE_BACK = run {
        val w = 409f; val h = 1063f
        val leftArm = intArrayOf(20, 100, 100, 95, 104, 240, 112, 300, 104, 342, 90, 400, 78, 450, 72, 520, 72, 580, 0, 580, 0, 100)
        Body(
            imageRes = R.drawable.female_rear,
            regions = mapOf(
                ExerciseCategory.BACK to listOf(
                    poly(w, h, 150, 60, 259, 60, 309, 95, 305, 240, 297, 300, 305, 342, 104, 342, 112, 300, 104, 240, 100, 95),
                ),
                ExerciseCategory.ARM to listOf(poly(w, h, *leftArm), poly(w, h, *mirror(leftArm, 409))),
                ExerciseCategory.LEG to listOf(
                    poly(w, h, 104, 342, 305, 342, 319, 400, 331, 450, 337, 520, 339, 700, 345, 945, 64, 945, 70, 700, 72, 520, 78, 450, 90, 400),
                ),
            ),
        )
    }

    private fun poly(width: Float, height: Float, vararg xy: Int) =
        Polygon(FloatArray(xy.size) { if (it % 2 == 0) xy[it] / width else xy[it] / height })

    /** 왼쪽 팔 다각형을 그림 가운데 기준으로 좌우 반전 → 오른쪽 팔 */
    private fun mirror(xy: IntArray, width: Int) = IntArray(xy.size) { if (it % 2 == 0) width - xy[it] else xy[it] }
}
