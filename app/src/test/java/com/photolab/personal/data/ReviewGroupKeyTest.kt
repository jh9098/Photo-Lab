package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReviewGroupKeyTest {
    private val ids = listOf("external_primary:1", "external_primary:2")
    private val bytes = mapOf("external_primary:1" to 100L, "external_primary:2" to 200L)
    private val revisions = mapOf("external_primary:1" to 10L, "external_primary:2" to 20L)

    @Test fun keyIsOrderIndependentSha256Hex() {
        val a = ReviewGroup("A", ids, ids[0], bytes, revisions).key
        val b = ReviewGroup("A", ids.reversed(), ids[0], bytes, revisions).key
        assertEquals(a, b)
        assertEquals(64, a.length)
        assertTrue(a.all { it in "0123456789abcdef" })
    }

    @Test fun typeIsPartOfKey() {
        assertNotEquals(
            ReviewGroup("A", ids, ids[0], bytes, revisions).key,
            ReviewGroup("B", ids, ids[0], bytes, revisions).key
        )
    }

    @Test fun revisionChangeInvalidatesSavedKey() {
        val changed = revisions + (ids[1] to 21L)
        assertNotEquals(
            ReviewGroup("A", ids, ids[0], bytes, revisions).key,
            ReviewGroup("A", ids, ids[0], bytes, changed).key
        )
    }

    @Test fun sizeChangeInvalidatesSavedKey() {
        val changed = bytes + (ids[1] to 201L)
        assertNotEquals(
            ReviewGroup("A", ids, ids[0], bytes, revisions).key,
            ReviewGroup("A", ids, ids[0], changed, revisions).key
        )
    }

    @Test fun missingRevisionDiffersFromZero() {
        assertNotEquals(
            ReviewGroup.groupKey("A", ids, bytes, emptyMap()),
            ReviewGroup.groupKey("A", ids, bytes, mapOf(ids[0] to 0L, ids[1] to 0L))
        )
    }

    @Test fun memberSetChangeInvalidatesSavedKey() {
        assertNotEquals(
            ReviewGroup.groupKey("A", ids, bytes, revisions),
            ReviewGroup.groupKey("A", listOf(ids[0]), bytes, revisions)
        )
    }
}
