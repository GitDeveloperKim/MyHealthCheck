package com.example.myapplication01.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class OwnerIdTest {

    @Test
    fun 같은_이메일은_항상_같은_id() {
        assertEquals(OwnerId.of("user@gmail.com"), OwnerId.of("user@gmail.com"))
    }

    @Test
    fun 대소문자와_앞뒤공백은_무시한다() {
        assertEquals(OwnerId.of("user@gmail.com"), OwnerId.of("  User@Gmail.COM "))
    }

    @Test
    fun 다른_이메일은_다른_id() {
        assertNotEquals(OwnerId.of("a@gmail.com"), OwnerId.of("b@gmail.com"))
    }

    @Test
    fun id는_64자리_16진수이고_이메일이_드러나지_않는다() {
        val id = OwnerId.of("user@gmail.com")

        assertEquals(64, id.length)
        assertTrue(id.all { it in '0'..'9' || it in 'a'..'f' })
        assertFalse(id.contains("user"))
    }

    @Test
    fun SHA256_값과_일치한다() {
        // echo -n "abc" | sha256sum
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", OwnerId.of("abc"))
    }
}
