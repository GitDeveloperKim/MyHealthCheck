package com.example.myapplication01.vo

import org.junit.Assert.assertEquals
import org.junit.Test

class HealthItemTest {

    @Test
    fun 세트와_횟수를_지정하지_않으면_3세트_10회다() {
        val item = HealthItem(0, "스쿼트", "하체 운동")

        assertEquals(3, item.sets)
        assertEquals(10, item.reps)
    }

    @Test
    fun 세트와_횟수를_지정하고_바꿀수_있다() {
        val item = HealthItem(0, "스쿼트", "하체 운동", sets = 5, reps = 12)
        assertEquals(5, item.sets)
        assertEquals(12, item.reps)

        item.sets = 2
        item.reps = 20
        assertEquals(2, item.sets)
        assertEquals(20, item.reps)
    }
}
