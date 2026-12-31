package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class VisualCoreTest {
    private val rng = Random(42)
    private val pixels = IntArray(1024) { rng.nextInt(0x1000000) }

    @Test fun identicalImageScoresNearOne() {
        val f = VisualCore.feature(pixels, 1.0)
        assertTrue(VisualCore.score(f, f) > .999)
    }

    @Test fun aspectRatioMismatchScoresZero() {
        val f = VisualCore.feature(pixels, 1.0)
        assertEquals(0.0, VisualCore.score(f, VisualCore.feature(pixels, 2.0)), 0.0)
    }

    @Test fun differentRandomImageScoresLow() {
        val f = VisualCore.feature(pixels, 1.0)
        val other = VisualCore.feature(IntArray(1024) { rng.nextInt(0x1000000) }, 1.0)
        assertTrue(VisualCore.score(f, other) < .97)
    }

    @Test fun flatImageIsRejected() {
        val flat = VisualCore.feature(IntArray(1024) { 0x777777 }, 1.0)
        assertEquals(0.0, VisualCore.score(flat, flat), 0.0)
    }

    @Test fun hammingDistanceCountsDifferentBits() {
        assertEquals(0, VisualCore.distance(0L, 0L))
        assertEquals(64, VisualCore.distance(0L, -1L))
        assertEquals(1, VisualCore.distance(0b1010L, 0b1011L))
    }

    @Test fun hammingIndexMatchesBruteForce() {
        val index = HammingIndex()
        val hashes = List(1000) { rng.nextLong() }
        hashes.forEachIndexed { i, h -> index.add(h, i) }
        for (h in hashes.take(100)) {
            val expected = hashes.indices.filter { VisualCore.distance(h, hashes[it]) <= 8 }.toSet()
            assertEquals(expected, index.find(h, 8).toSet())
        }
    }
}
