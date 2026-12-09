package com.example.myapplication01.data.energy

import android.content.Context
import androidx.annotation.StringRes
import com.example.myapplication01.R

/**
 * BMI (체질량지수) = 몸무게(kg) ÷ 키(m)².
 * 높고 낮음은 **대한비만학회 기준(2022)** — 한국인은 서양 기준(25 · 30)보다 낮은 값에서 건강 위험이 커져 기준이 낮다.
 *   18.5 미만 저체중 · 18.5~22.9 정상 · 23~24.9 비만 전단계 · 25 이상 비만
 * BMI 는 근육량을 구분하지 못해, 근육이 많은 사람은 실제보다 높게 나올 수 있다.
 */
object Bmi {

    enum class Level(@StringRes val labelRes: Int) {
        LOW(R.string.bmi_low),
        NORMAL(R.string.bmi_normal),
        SLIGHTLY_HIGH(R.string.bmi_slightly_high),
        HIGH(R.string.bmi_high);

        fun label(context: Context): String = context.getString(labelRes)
    }

    const val NORMAL_FROM = 18.5
    const val SLIGHTLY_HIGH_FROM = 23.0
    const val HIGH_FROM = 25.0

    /** 키 · 몸무게가 0 이하면 null */
    fun of(heightCm: Float, weightKg: Float): Double? {
        if (heightCm <= 0f || weightKg <= 0f) return null
        val m = heightCm / 100.0
        return weightKg / (m * m)
    }

    /** 화면에 보이는 값(소수 첫째 자리)으로 판정한다 → "22.9 보통", "23.0 조금 높음" 처럼 숫자와 판정이 어긋나지 않게 */
    fun level(bmi: Double): Level {
        val shown = Math.round(bmi * 10) / 10.0
        return when {
            shown < NORMAL_FROM -> Level.LOW
            shown < SLIGHTLY_HIGH_FROM -> Level.NORMAL
            shown < HIGH_FROM -> Level.SLIGHTLY_HIGH
            else -> Level.HIGH
        }
    }
}
