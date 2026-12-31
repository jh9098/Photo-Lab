package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SimilarCoreTest {
    private val items = (1..40).map { SimilarItem("$it", null, it.toLong(), false, false, 100) }
    private fun e(a: Int, b: Int) = VisualPair("$a", "$b", .9)

    @Test fun classifyThresholds() {
        assertNull(SimilarCore.classify(.79, true))
        assertEquals("C", SimilarCore.classify(.81, true))
        assertNull(SimilarCore.classify(.81, false))
        assertEquals("C", SimilarCore.classify(.90, false))
        assertEquals("B", SimilarCore.classify(.98, false))
    }

    @Test fun chainIsNotMergedTransitively() {
        val chain = SimilarCore.groups(items, listOf(e(1, 2), e(2, 3)), "C")
        assertEquals(1, chain.size)
        assertEquals(2, chain[0].members.size)
        assertEquals("3", chain[0].keep.id)
    }

    @Test fun blockedIdsAreExcluded() {
        assertTrue(SimilarCore.groups(items, listOf(e(1, 2)), "C", setOf("1")).isEmpty())
    }

    @Test fun completeGraphSplitsAtMaxSizeWithoutOverlap() {
        val all = (1..40).flatMap { a -> (a + 1..40).map { b -> e(a, b) } }
        val groups = SimilarCore.groups(items, all, "C")
        assertEquals(listOf(30, 10), groups.map { it.members.size })
        assertEquals(40, groups.flatMap { it.members }.map { it.id }.distinct().size)
    }

    @Test fun triangleBecomesOneGroupOfThree() {
        val g = SimilarCore.groups(items, listOf(e(1, 2), e(2, 3), e(1, 3)), "C").single()
        assertEquals(3, g.members.size)
    }

    @Test fun maxSizeBelowTwoIsRejected() {
        var threw = false
        try {
            SimilarCore.groups(items, listOf(e(1, 2)), "C", maxSize = 1)
        } catch (ex: IllegalArgumentException) {
            threw = true
        }
        assertTrue(threw)
    }

    @Test fun similarItemCarriesRevision() {
        val withRevision = SimilarItem("x", null, 10, false, false, 5, revision = 77)
        assertEquals(77L, withRevision.revision)
        assertEquals(0L, SimilarItem("y", null, 10, false, false, 5).revision)
    }
}
