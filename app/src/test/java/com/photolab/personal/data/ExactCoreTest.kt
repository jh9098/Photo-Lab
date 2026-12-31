package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.security.MessageDigest

class ExactCoreTest {
    private fun hash(s: String, n: Long = s.length.toLong()) =
        ExactCore.digest(ByteArrayInputStream(s.toByteArray()), n)

    @Test fun knownSha256() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            hash("abc")
        )
    }

    @Test fun differentBytesDiffer() {
        assertNotEquals(hash("abc"), hash("abd"))
    }

    @Test fun lengthMismatchReturnsNull() {
        assertNull(hash("abc", 2))
        assertNull(hash("abc", 4))
    }

    @Test fun emptyStreamHasEmptySha256() {
        assertEquals(
            "e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855",
            ExactCore.digest(ByteArrayInputStream(ByteArray(0)), 0)
        )
    }

    @Test fun streamAtBufferBoundaryMatchesMessageDigest() {
        val data = ByteArray(128 * 1024 + 7) { (it * 31 + 17).toByte() }
        val expected = MessageDigest.getInstance("SHA-256").digest(data)
            .joinToString("") { "%02x".format(it.toInt() and 255) }
        val actual = ExactCore.digest(ByteArrayInputStream(data), data.size.toLong())
        assertEquals(expected, actual)
        assertNull(ExactCore.digest(ByteArrayInputStream(data), data.size.toLong() - 1))
    }

    @Test fun checkCallbackIsInvokedAndCanAbort() {
        var calls = 0
        val data = ByteArray(300 * 1024) { 1 }
        assertNotNull(ExactCore.digest(ByteArrayInputStream(data), data.size.toLong()) { calls++ })
        assertTrue(calls >= 3)
        var stopped = false
        try {
            ExactCore.digest(ByteArrayInputStream(data), data.size.toLong()) {
                if (++calls > 1) throw IllegalStateException("cancelled")
            }
        } catch (e: IllegalStateException) {
            stopped = true
        }
        assertTrue(stopped)
    }

    @Test fun favoriteThenCameraThenIdPicksKeep() {
        val h = hash("abc")!!
        val a = ExactItem("a", 3)
        val b = ExactItem("b", 3, favorite = true)
        val c = ExactItem("c", 3, camera = true)
        val g = ExactCore.groups(listOf(a to h, b to h, c to h)).single()
        assertEquals(b, g.keep)
        assertEquals(6L, g.potentialBytes)
        assertEquals(c, ExactCore.groups(listOf(a to h, c to h)).single().keep)
        assertEquals(
            "a",
            ExactCore.groups(listOf(ExactItem("b", 3, camera = true) to h, ExactItem("a", 3, camera = true) to h)).single().keep.id
        )
    }

    @Test fun differentHashOrSizeIsNotGrouped() {
        val h = hash("abc")!!
        assertTrue(ExactCore.groups(listOf(ExactItem("a", 3) to h, ExactItem("b", 3) to hash("abd")!!)).isEmpty())
        assertTrue(ExactCore.groups(listOf(ExactItem("a", 3) to h, ExactItem("d", 4) to h)).isEmpty())
        assertTrue(ExactCore.groups(listOf(ExactItem("a", 3) to h)).isEmpty())
    }

    @Test fun revisionTravelsWithExactItem() {
        val h = hash("abc")!!
        val g = ExactCore.groups(listOf(ExactItem("a", 3, revision = 5) to h, ExactItem("b", 3, revision = 9) to h)).single()
        assertEquals(mapOf("a" to 5L, "b" to 9L), g.members.associate { it.id to it.revision })
    }
}
