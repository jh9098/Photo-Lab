package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCoreTest {
    private fun video(
        id: String,
        bytes: Long,
        name: String = "$id.mp4",
        folder: String = "DCIM/Camera/",
        durationMs: Long = 83_000L,
        width: Int = 1920,
        height: Int = 1080,
        takenAt: Long? = 1_791_792_660_000L,
        modifiedAt: Long = 1_791_792_660_000L,
        revision: Long = 7L,
        camera: Boolean = folder.startsWith("DCIM/Camera", ignoreCase = true),
        infoComplete: Boolean = takenAt != null && width > 0 && height > 0 && durationMs > 0
    ) = VideoItem(id, bytes, name, folder, durationMs, width, height, takenAt, modifiedAt, revision, camera, infoComplete)

    @Test fun sizeCandidatesKeepOnlySharedPositiveSizes() {
        val items = listOf(
            video("v:1", 1000),
            video("v:2", 1000),
            video("v:3", 2000),
            video("v:4", 3000),
            video("v:5", 3000),
            video("v:6", 3000),
            video("v:7", 0),
            video("v:8", 0)
        )
        val candidates = VideoCore.sizeCandidates(items)
        assertEquals(listOf("v:1", "v:2", "v:4", "v:5", "v:6"), candidates.map { it.id })
        assertEquals(emptyList<VideoItem>(), VideoCore.sizeCandidates(emptyList()))
        assertEquals(
            emptyList<VideoItem>(),
            VideoCore.sizeCandidates(listOf(video("v:9", 500), video("v:10", 0), video("v:11", 0)))
        )
    }

    @Test fun groupsRequireSameSizeAndSameSha256() {
        val a = video("v:1", 1000, revision = 1)
        val b = video("v:2", 1000, revision = 2)
        val c = video("v:3", 1000, revision = 3)
        val other = video("v:4", 1000, revision = 4)
        val hashed = listOf(
            a to "hash-a",
            b to "hash-a",
            c to "hash-b",
            other to "hash-a"
        )
        val groups = VideoCore.groups(hashed)
        assertEquals(1, groups.size)
        assertEquals("hash-a", groups[0].hash)
        assertEquals(setOf("v:1", "v:2", "v:4"), groups[0].members.map { it.id }.toSet())
        assertEquals(3, groups[0].members.size)
        assertEquals(2000L, groups[0].potentialBytes)
        assertEquals(4L, groups[0].members.first { it.id == "v:4" }.revision)

        // Same hash but different size must never be grouped together.
        val mixedSize = VideoCore.groups(
            listOf(video("v:5", 1000, revision = 1) to "hash-x", video("v:6", 1001, revision = 1) to "hash-x")
        )
        assertTrue(mixedSize.isEmpty())
        assertTrue(VideoCore.groups(emptyList()).isEmpty())
    }

    @Test fun keepPrefersCompleteInfoThenCameraThenNewerDateThenStableId() {
        val complete = video("v:9", 1000, infoComplete = true, camera = false, takenAt = 10L)
        val incompleteCamera = video("v:1", 1000, infoComplete = false, camera = true, takenAt = 99L)
        val g1 = VideoCore.groups(listOf(incompleteCamera to "h", complete to "h")).single()
        assertEquals("v:9", g1.keep.id)

        val camera = video("v:5", 1000, infoComplete = true, camera = true, takenAt = 10L)
        val noCamera = video("v:2", 1000, infoComplete = true, camera = false, takenAt = 10L)
        val g2 = VideoCore.groups(listOf(noCamera to "h", camera to "h")).single()
        assertEquals("v:5", g2.keep.id)

        val newer = video("v:8", 1000, infoComplete = true, camera = true, takenAt = 20L)
        val older = video("v:3", 1000, infoComplete = true, camera = true, takenAt = 10L)
        val g3 = VideoCore.groups(listOf(older to "h", newer to "h")).single()
        assertEquals("v:8", g3.keep.id)

        val idLow = video("v:2", 1000, infoComplete = true, camera = true, takenAt = 10L)
        val idHigh = video("v:7", 1000, infoComplete = true, camera = true, takenAt = 10L)
        val g4 = VideoCore.groups(listOf(idHigh to "h", idLow to "h")).single()
        assertEquals("v:2", g4.keep.id)
    }

    @Test fun formatDurationUsesMinutesAndHours() {
        assertEquals("00:00", VideoCore.formatDuration(0))
        assertEquals("00:00", VideoCore.formatDuration(-5))
        assertEquals("00:59", VideoCore.formatDuration(59_999))
        assertEquals("01:00", VideoCore.formatDuration(60_000))
        assertEquals("01:23", VideoCore.formatDuration(83_000))
        assertEquals("03:05", VideoCore.formatDuration(185_000))
        assertEquals("1:00:00", VideoCore.formatDuration(3_600_000))
        assertEquals("1:02:03", VideoCore.formatDuration(3_723_000))
        assertEquals("12:34:56", VideoCore.formatDuration(45_296_000))
    }

    @Test fun displayMetaIncludesDurationAndFallsBackToModifiedDate() {
        val withTaken = video(
            "v:1", 1_500_000L, name = "VID_1.mp4", durationMs = 83_000L,
            takenAt = 1_700_000_000_000L, modifiedAt = 1_700_000_100_000L
        )
        val withTakenMeta = withTaken.toDisplayMeta()
        assertEquals("VID_1.mp4", withTakenMeta.name)
        assertEquals("DCIM/Camera/", withTakenMeta.folder)
        assertEquals(83_000L, withTakenMeta.durationMs)
        assertEquals(1_700_000_000_000L, withTakenMeta.takenAt)
        assertEquals(1_500_000L, withTakenMeta.bytes)
        assertTrue(DisplayFormat.metaLine(withTakenMeta).startsWith("01:23 · 1920×1080 · 1.4 MB"))
        assertTrue(withTaken.camera)

        val noTaken = video("v:2", 1_000L, takenAt = null, modifiedAt = 1_700_000_100_000L, infoComplete = false)
        assertEquals(1_700_000_100_000L, noTaken.toDisplayMeta().takenAt)
        assertFalse(noTaken.infoComplete)
    }
}
