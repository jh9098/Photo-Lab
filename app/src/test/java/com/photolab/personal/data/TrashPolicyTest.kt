package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrashPolicyTest {
    private val ids = listOf("external_primary:1", "external_primary:2", "external_primary:3")
    private val bytes = mapOf(ids[0] to 100L, ids[1] to 200L, ids[2] to 300L)
    private val revs = mapOf(ids[0] to 1L, ids[1] to 2L, ids[2] to 3L)

    private fun group(type: String = "A", memberIds: List<String> = ids, keep: String = memberIds.first()) =
        ReviewGroup(type, memberIds, keep, bytes.filterKeys { it in memberIds }, revs.filterKeys { it in memberIds })

    @Test fun groupCandidatesNeverIncludeKeep() {
        val g = group()
        assertEquals(listOf(ids[1], ids[2]), TrashPolicy.groupCandidates(g, ids[0]))
        assertFalse(TrashPolicy.groupCandidates(g, ids[2]).contains(ids[2]))
        assertEquals(listOf(ids[0], ids[1]), TrashPolicy.groupCandidates(g, ids[2]))
    }

    @Test fun tabCandidatesUseSelectedKeepAndFilterByType() {
        val g1 = group("A")
        val g2 = group("B", listOf("external_primary:4", "external_primary:5"))
        val g3 = group("A", listOf("external_primary:6", "external_primary:7"))
        val keepOf: (ReviewGroup) -> String = { if (it.key == g3.key) "external_primary:7" else it.recommended }
        val candidates = TrashPolicy.tabCandidates(listOf(g1, g2, g3), "A", keepOf)
        assertEquals(listOf(ids[1], ids[2], "external_primary:6"), candidates)
        assertFalse(candidates.contains("external_primary:7"))
        assertFalse(candidates.contains("external_primary:4"))
    }

    @Test fun tabCandidatesAreDeduplicated() {
        val a = group("A", listOf("v:1", "v:9"), "v:1")
        val b = ReviewGroup("A", listOf("v:2", "v:9"), "v:2", mapOf("v:2" to 2L, "v:9" to 9L))
        val candidates = TrashPolicy.tabCandidates(listOf(a, b), "A") { it.recommended }
        assertEquals(listOf("v:9"), candidates)
    }

    @Test fun batchCapsAtLimitAndReportsRemaining() {
        val many = (1..250).map { "v:$it" }
        val batch = TrashPolicy.batch(many)
        assertEquals(100, batch.ids.size)
        assertEquals(150, batch.remaining)
        assertEquals("v:1", batch.ids.first())
        assertEquals("v:100", batch.ids.last())
        val custom = TrashPolicy.batch(listOf("a", "b", "c", "b"), limit = 2)
        assertEquals(listOf("a", "b"), custom.ids)
        assertEquals(1, custom.remaining)
        assertEquals(0, TrashPolicy.batch(emptyList()).ids.size)
        assertEquals(0, TrashPolicy.batch(emptyList()).remaining)
    }

    @Test fun batchNoticeOnlyWhenOverLimit() {
        assertNull(TrashPolicy.batchNotice(100))
        assertNull(TrashPolicy.batchNotice(3))
        val notice = TrashPolicy.batchNotice(250)
        assertNotNull(notice)
        assertTrue(notice!!.contains("100"))
        assertTrue(notice.contains("250"))
        assertTrue(notice.contains("남은 150장"))
    }

    @Test fun canRequestRequiresApi30FullAccessLiveAndCandidates() {
        assertTrue(TrashPolicy.canRequest(30, true, false, false, 1))
        assertTrue(TrashPolicy.canRequest(35, true, false, false, 3))
        assertFalse(TrashPolicy.canRequest(29, true, false, false, 3))
        assertFalse(TrashPolicy.canRequest(35, false, false, false, 3))
        assertFalse(TrashPolicy.canRequest(35, true, true, false, 3))
        assertFalse(TrashPolicy.canRequest(35, true, false, true, 3))
        assertFalse(TrashPolicy.canRequest(35, true, false, false, 0))
    }

    @Test fun lockedReasonExplainsWhyDisabled() {
        assertEquals(TrashPolicy.LOCKED_API_MESSAGE, TrashPolicy.lockedReason(29, true, false, false))
        assertEquals(TrashPolicy.LOCKED_PARTIAL_MESSAGE, TrashPolicy.lockedReason(35, false, false, false))
        assertEquals(TrashPolicy.LOCKED_ARCHIVED_MESSAGE, TrashPolicy.lockedReason(35, true, true, false))
        assertEquals(TrashPolicy.LOCKED_RUNNING_MESSAGE, TrashPolicy.lockedReason(35, true, false, true))
        assertNull(TrashPolicy.lockedReason(35, true, false, false))
    }

    @Test fun applyTrashRemovesOnlyRequestedAndDropsSmallGroups() {
        val g1 = group("A")
        val g2 = group("B", listOf("external_primary:4", "external_primary:5"))
        val updated = TrashPolicy.applyTrash(listOf(g1, g2), listOf(ids[1]))
        assertEquals(2, updated.size)
        assertEquals(listOf(ids[0], ids[2]), updated[0].ids)
        assertEquals(ids[0], updated[0].recommended)
        assertFalse(updated[0].bytes.containsKey(ids[1]))
        assertFalse(updated[0].revisions.containsKey(ids[1]))
        assertEquals(g2, updated[1])

        val dropped = TrashPolicy.applyTrash(listOf(g1, g2), listOf(ids[1], ids[2]))
        assertEquals(listOf(g2), dropped)

        val keepRemoved = TrashPolicy.applyTrash(listOf(g1), listOf(ids[0]))
        assertEquals(listOf(ids[1], ids[2]), keepRemoved[0].ids)
        assertEquals(ids[1], keepRemoved[0].recommended)

        assertEquals(emptyList<ReviewGroup>(), TrashPolicy.applyTrash(listOf(g1), ids))
    }
}
