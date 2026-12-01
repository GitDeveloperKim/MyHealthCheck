package com.example.myapplication01.ui.body

import com.example.myapplication01.R
import com.example.myapplication01.data.db.ExerciseCategory
import com.example.myapplication01.vo.Sex

/**
 * 프로필 body 그림 위에 부하를 칠할 부위 영역.
 * 좌표는 각 그림의 픽셀 좌표(다각형)를 그림 크기로 나눈 비율(0~1)이다.
 * 실제로 칠할 때는 그림이 있는 픽셀에만 색이 들어가므로, 영역은 대략적인 경계면 된다.
 *
 * 🖌️ TODO (그림 보완 — Claude 담당, README 기획안 5장)
 * 지금 그림(ic_muscles: 남, ic_muscles_female: 여)은 상체 앞모습뿐이라 **가슴 · 배 · 팔**만 영역이 있고
 * **다리 · 등**은 표시할 수 없다. 기존 그림의 분위기(굵은 검정 외곽선, 단순한 면 채색, 피부톤 팔레트)를 분석해
 * 하체까지 포함한 전신 앞모습 + 뒷모습(등) 그림을 남/여 각각 보완하고, 여기에 LEG · BACK 영역을 추가한다.
 */
object BodyRegions {

    /** 비율 좌표 다각형: [x0, y0, x1, y1, ...] */
    class Polygon(val points: FloatArray)

    data class Body(
        val imageRes: Int,
        val regions: Map<ExerciseCategory, List<Polygon>>,
    )

    fun forSex(sex: Sex?): Body = if (sex == Sex.FEMALE) FEMALE else MALE

    /** 그림에 영역이 있는(=칠할 수 있는) 부위 */
    fun drawable(sex: Sex?): Set<ExerciseCategory> = forSex(sex).regions.keys

    // ---------- ic_muscles.png (512 × 512, 남성 상체) ----------

    private val MALE = run {
        val s = 512f
        // 팔 안쪽 경계와 가슴 바깥쪽 경계는 같은 점을 써서 색이 겹치지 않게 한다 (어깨 삼각근은 팔에 포함)
        val leftArm = intArrayOf(40, 62, 150, 62, 156, 110, 150, 170, 132, 215, 122, 300, 108, 512, 0, 512, 0, 300, 8, 200, 24, 110)
        Body(
            imageRes = R.drawable.ic_muscles,
            regions = mapOf(
                ExerciseCategory.CHEST to listOf(
                    poly(s, 150, 62, 362, 62, 356, 110, 362, 170, 364, 216, 256, 226, 148, 216, 150, 170, 156, 110),
                ),
                ExerciseCategory.ABS to listOf(
                    poly(s, 172, 228, 340, 228, 348, 330, 332, 425, 256, 445, 180, 425, 164, 330),
                ),
                ExerciseCategory.ARM to listOf(poly(s, *leftArm), poly(s, *mirror(leftArm, 512))),
            ),
        )
    }

    // ---------- ic_muscles_female.png (1024 × 1024, 여성 상체) ----------

    private val FEMALE = run {
        val s = 1024f
        val leftArm = intArrayOf(150, 140, 285, 125, 268, 300, 246, 500, 205, 700, 190, 1024, 0, 1024, 0, 700, 40, 500, 58, 300, 88, 180)
        Body(
            imageRes = R.drawable.ic_muscles_female,
            regions = mapOf(
                ExerciseCategory.CHEST to listOf(
                    poly(s, 286, 140, 738, 140, 762, 400, 748, 545, 512, 558, 276, 545, 262, 400),
                ),
                ExerciseCategory.ABS to listOf(
                    poly(s, 298, 560, 726, 560, 738, 700, 702, 785, 512, 795, 322, 785, 286, 700),
                ),
                ExerciseCategory.ARM to listOf(poly(s, *leftArm), poly(s, *mirror(leftArm, 1024))),
            ),
        )
    }

    private fun poly(size: Float, vararg xy: Int) = Polygon(FloatArray(xy.size) { xy[it] / size })

    /** 왼쪽 팔 다각형을 그림 가운데 기준으로 좌우 반전 → 오른쪽 팔 */
    private fun mirror(xy: IntArray, width: Int) = IntArray(xy.size) { if (it % 2 == 0) width - xy[it] else xy[it] }
}
