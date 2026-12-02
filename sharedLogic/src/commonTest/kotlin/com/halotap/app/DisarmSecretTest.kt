package com.halotap.app

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals

class DisarmSecretTest {

    @Test
    fun theSameCodeLoadedTwiceIsEqual() {
        val first = DisarmSecret.ofEncoded("2468")
        val second = DisarmSecret.ofEncoded("2468")

        assertEquals(first, second)
        assertEquals(first.hashCode(), second.hashCode())
    }

    @Test
    fun aPinAndThePatternWithTheSameEncodingAreEqual() {
        assertEquals(DisarmSecret.ofPattern(listOf(1, 2, 3, 4)), DisarmSecret.ofEncoded("1-2-3-4"))
    }

    @Test
    fun differentCodesAreNotEqual() {
        assertNotEquals(DisarmSecret.ofPin("2468"), DisarmSecret.ofPin("2469"))
    }

    @Test
    fun printingASecretRevealsNothingAboutIt() {
        val secret = DisarmSecret.ofPin("2468")

        assertFalse("2468" in secret.toString())
        assertFalse(secret.hashCode().toString(radix = 16) in secret.toString())
    }
}
