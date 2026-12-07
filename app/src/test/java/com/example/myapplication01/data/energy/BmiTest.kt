package com.example.myapplication01.data.energy

import com.example.myapplication01.data.energy.Bmi.Level
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** BMI 계산과 높고 낮음 (대한비만학회 기준) */
class BmiTest {

    @Test
    fun 몸무게_나누기_키_제곱() {
        assertEquals(22.857, Bmi.of(175f, 70f)!!, 0.001)
        assertEquals(26.122, Bmi.of(175f, 80f)!!, 0.001)
        assertNull(Bmi.of(0f, 70f))
        assertNull(Bmi.of(175f, 0f))
    }

    @Test
    fun 기준_경계() {
        assertEquals(Level.LOW, Bmi.level(18.4))
        assertEquals(Level.NORMAL, Bmi.level(18.5))
        assertEquals(Level.NORMAL, Bmi.level(22.9))
        assertEquals(Level.SLIGHTLY_HIGH, Bmi.level(23.0))
        assertEquals(Level.SLIGHTLY_HIGH, Bmi.level(24.9))
        assertEquals(Level.HIGH, Bmi.level(25.0))
        assertEquals(Level.HIGH, Bmi.level(32.0))
    }

    @Test
    fun 화면에_보이는_숫자로_판정한다() {
        // 22.96 은 화면에 23.0 으로 보이므로 "조금 높음", 18.46 은 18.5 로 보이므로 "보통"
        assertEquals(Level.SLIGHTLY_HIGH, Bmi.level(22.96))
        assertEquals(Level.NORMAL, Bmi.level(18.46))
        assertEquals(Level.NORMAL, Bmi.level(22.94))
    }

    @Test
    fun 글자() {
        assertEquals(
            listOf(com.example.myapplication01.R.string.bmi_low, com.example.myapplication01.R.string.bmi_normal, com.example.myapplication01.R.string.bmi_slightly_high, com.example.myapplication01.R.string.bmi_high),
            Level.values().map { it.labelRes },
        )
    }
}
