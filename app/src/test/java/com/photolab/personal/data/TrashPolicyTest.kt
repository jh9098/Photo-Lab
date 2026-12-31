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

    // ---- DEV12: similar photo (C) checkbox mode ----

    @Test fun similarCheckboxModeDefaultsToZeroCandidates() {
        val c = group("C", listOf("external_primary:10", "external_primary:11", "external_primary:12"), keep = "external_primary:10")
        assertEquals(emptyList<String>(), TrashPolicy.groupCandidates(c, c.recommended))
        assertEquals(emptyList<String>(), TrashPolicy.tabCandidates(listOf(c), "C") { it.recommended })
        assertEquals(emptyList<String>(), TrashPolicy.checkedCandidates(listOf(c)))
        assertTrue(TrashPolicy.isCheckboxType("C"))
        assertFalse(TrashPolicy.isCheckboxType("A"))
        assertFalse(TrashPolicy.isCheckboxType("B"))
        assertFalse(TrashPolicy.isCheckboxType("V"))
    }

    @Test fun similarCheckboxReturnsOnlyCheckedIdsAndExcludesUncheckedGroups() {
        val c1 = group("C", listOf("external_primary:10", "external_primary:11", "external_primary:12"), keep = "external_primary:10")
        val c2 = group("C", listOf("external_primary:20", "external_primary:21"), keep = "external_primary:20")
        val checked = c1.copy(trashIds = setOf("external_primary:11"))
        val candidates = TrashPolicy.tabCandidates(listOf(checked, c2), "C") { it.recommended }
        assertEquals(listOf("external_primary:11"), candidates)
        assertEquals(listOf("external_primary:11"), TrashPolicy.checkedCandidates(listOf(checked, c2)))
        // keepId is ignored in checkbox mode (even another member's ID).
        assertEquals(listOf("external_primary:11"), TrashPolicy.groupCandidates(checked, "external_primary:12"))
        assertEquals(emptyList<String>(), TrashPolicy.groupCandidates(c2, "external_primary:20"))
        // Radio groups keep the keep-radio behavior even if trashIds were somehow populated.
        val a = group("A").copy(trashIds = setOf(ids[1]))
        assertEquals(listOf(ids[1], ids[2]), TrashPolicy.groupCandidates(a, ids[0]))
    }

    @Test fun similarCheckboxAllowsExplicitAllSelectionButNeverImplicit() {
        val c = group("C", listOf("v:1", "v:2"), keep = "v:1")
        assertEquals(emptyList<String>(), TrashPolicy.groupCandidates(c, "v:1"))
        val all = c.copy(trashIds = setOf("v:1", "v:2"))
        assertEquals(listOf("v:1", "v:2"), TrashPolicy.groupCandidates(all, "v:1"))
        assertEquals(listOf("v:1"), TrashPolicy.groupCandidates(c.copy(trashIds = setOf("v:1")), "v:1"))
        // Trashing one member of a 2-photo group leaves a single photo, so the group is dropped.
        assertEquals(emptyList<ReviewGroup>(), TrashPolicy.applyTrash(listOf(c), listOf("v:1")))
    }

    @Test fun toggleTrashAddsRemovesAndIgnoresNonMembers() {
        val c = group("C", listOf("v:1", "v:2", "v:3"), keep = "v:1")
        val one = TrashPolicy.toggleTrash(c, "v:2")
        assertEquals(setOf("v:2"), one.trashIds)
        val two = TrashPolicy.toggleTrash(one, "v:3")
        assertEquals(setOf("v:2", "v:3"), two.trashIds)
        val back = TrashPolicy.toggleTrash(two, "v:2")
        assertEquals(setOf("v:3"), back.trashIds)
        val unknown = TrashPolicy.toggleTrash(back, "v:99")
        assertTrue(unknown === back)
    }

    @Test fun applyTrashFiltersSimilarCheckboxState() {
        val c = group("C", listOf("v:1", "v:2", "v:3"), keep = "v:1").copy(trashIds = setOf("v:2", "v:3"))
        val updated = TrashPolicy.applyTrash(listOf(c), listOf("v:2"))
        assertEquals(1, updated.size)
        assertEquals(listOf("v:1", "v:3"), updated[0].ids)
        assertEquals(setOf("v:3"), updated[0].trashIds)
        assertEquals("C", updated[0].type)
    }

    // ---- DEV12: auto-continuation batch queue ----

    @Test fun startQueueSplitsIntoBatchesAndContinuesAutomatically() {
        val many = (1..250).map { "v:$it" }
        val q = TrashPolicy.startQueue(many)!!
        assertEquals(250, q.total)
        assertEquals(3, q.batchesTotal)
        assertEquals(0, q.batchesDone)
        assertEquals((1..100).map { "v:$it" }, q.activeIds)
        assertEquals(150, q.pendingIds.size)
        assertEquals(250, q.remainingCount)
        assertFalse(q.isLastBatch)

        val afterFirst = TrashPolicy.nextBatch(q)
        assertEquals(1, afterFirst.batchesDone)
        assertEquals(100, afterFirst.completedIds.size)
        assertEquals((101..200).map { "v:$it" }, afterFirst.activeIds)
        assertEquals(50, afterFirst.pendingIds.size)
        assertEquals(150, afterFirst.remainingCount)
        assertFalse(afterFirst.isLastBatch)
        assertEquals("1/3 배치 완료 · 다음 배치 진행 중 (남은 150장)", TrashPolicy.progressNotice(afterFirst))

        val afterSecond = TrashPolicy.nextBatch(afterFirst)
        assertEquals(2, afterSecond.batchesDone)
        assertEquals(200, afterSecond.completedIds.size)
        assertEquals((201..250).map { "v:$it" }, afterSecond.activeIds)
        assertTrue(afterSecond.pendingIds.isEmpty())
        assertTrue(afterSecond.isLastBatch)
        assertEquals(50, afterSecond.remainingCount)

        val done = TrashPolicy.nextBatch(afterSecond)
        assertEquals(3, done.batchesDone)
        assertEquals(250, done.completedIds.size)
        assertTrue(done.activeIds.isEmpty())
        assertTrue(done.pendingIds.isEmpty())
        assertEquals(0, done.remainingCount)
        assertEquals("총 250장 휴지통 이동 완료", TrashPolicy.completeNotice(done.completedIds.size))
    }

    @Test fun queueCancelStopsAndReportsCompletedCount() {
        assertEquals("휴지통 이동이 취소되었습니다 · 사진은 그대로입니다", TrashPolicy.cancelNotice(0, 250))
        val canceled = TrashPolicy.cancelNotice(100, 150)
        assertTrue(canceled.contains("취소"))
        assertTrue(canceled.contains("100장 완료"))
        assertTrue(canceled.contains("150장 남음"))
    }

    @Test fun startQueueDeduplicatesSmallInputsAndHandlesEmpty() {
        assertNull(TrashPolicy.startQueue(emptyList()))
        val single = TrashPolicy.startQueue(listOf("v:1", "v:2", "v:1"))!!
        assertEquals(2, single.total)
        assertEquals(1, single.batchesTotal)
        assertEquals(listOf("v:1", "v:2"), single.activeIds)
        assertTrue(single.pendingIds.isEmpty())
        assertTrue(single.isLastBatch)
        assertEquals(1, TrashPolicy.batchCount(100))
        assertEquals(2, TrashPolicy.batchCount(101))
        assertEquals(0, TrashPolicy.batchCount(0))
    }

    @Test fun queueNoticeOnlyWhenOverLimit() {
        assertNull(TrashPolicy.queueNotice(100))
        assertNull(TrashPolicy.queueNotice(3))
        val notice = TrashPolicy.queueNotice(250)!!
        assertTrue(notice.contains("250"))
        assertTrue(notice.contains("100장씩"))
        assertTrue(notice.contains("3회"))
    }
}
