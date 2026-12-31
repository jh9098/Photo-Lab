package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CollectionChangePolicyTest {
    private val volumes = listOf("external_primary")
    private val versions = mapOf("external_primary" to "v1")
    private val generations = mapOf("external_primary" to 100L)

    @Test fun unchangedCollectionIsNotFlagged() {
        val status = CollectionChangePolicy.evaluate(volumes, listOf("external_primary"), versions, versions, generations, generations)
        assertEquals(CollectionChangePolicy.Status.UNCHANGED, status)
        assertFalse(CollectionChangePolicy.mustAbort(status))
        assertNull(CollectionChangePolicy.notice(false, false, false))
    }

    @Test fun generationTickOnlyIsWarningNotAbort() {
        // Another app adding a screenshot/KakaoTalk image/audio bumps the global generation mid-analysis.
        val status = CollectionChangePolicy.evaluate(volumes, listOf("external_primary"), versions, versions, generations, mapOf("external_primary" to 101L))
        assertEquals(CollectionChangePolicy.Status.PARTIAL_CHANGE, status)
        assertFalse(CollectionChangePolicy.mustAbort(status))
    }

    @Test fun versionChangeOnlyIsWarningNotAbort() {
        val status = CollectionChangePolicy.evaluate(volumes, listOf("external_primary"), versions, mapOf("external_primary" to "v2"), generations, generations)
        assertEquals(CollectionChangePolicy.Status.PARTIAL_CHANGE, status)
        assertFalse(CollectionChangePolicy.mustAbort(status))
    }

    @Test fun addedVolumeAborts() {
        val status = CollectionChangePolicy.evaluate(volumes, listOf("external_primary", "1a2b-3c4d"), versions, versions, generations, generations)
        assertEquals(CollectionChangePolicy.Status.VOLUMES_CHANGED, status)
        assertTrue(CollectionChangePolicy.mustAbort(status))
    }

    @Test fun removedVolumeAborts() {
        val status = CollectionChangePolicy.evaluate(
            listOf("external_primary", "1a2b-3c4d"), listOf("external_primary"),
            mapOf("external_primary" to "v1", "1a2b-3c4d" to "v1"), mapOf("external_primary" to "v1"),
            mapOf("external_primary" to 100L, "1a2b-3c4d" to 5L), mapOf("external_primary" to 100L)
        )
        assertEquals(CollectionChangePolicy.Status.VOLUMES_CHANGED, status)
        assertTrue(CollectionChangePolicy.mustAbort(status))
    }

    @Test fun volumeOrderDoesNotCountAsChange() {
        val status = CollectionChangePolicy.evaluate(listOf("a", "b"), listOf("b", "a"), emptyMap(), emptyMap(), emptyMap(), emptyMap())
        assertEquals(CollectionChangePolicy.Status.UNCHANGED, status)
        assertFalse(CollectionChangePolicy.mustAbort(status))
    }

    @Test fun noticeShowsWhenAnyStageSawPartialChange() {
        assertEquals(CollectionChangePolicy.PARTIAL_CHANGE_NOTICE, CollectionChangePolicy.notice(true, false, false))
        assertEquals(CollectionChangePolicy.PARTIAL_CHANGE_NOTICE, CollectionChangePolicy.notice(false, true, false))
        assertEquals(CollectionChangePolicy.PARTIAL_CHANGE_NOTICE, CollectionChangePolicy.notice(false, false, true))
        assertNull(CollectionChangePolicy.notice(false, false, false))
    }

    @Test fun partialChangeNoticeTextMatchesExpected() {
        assertEquals("분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석", CollectionChangePolicy.PARTIAL_CHANGE_NOTICE)
    }
}
