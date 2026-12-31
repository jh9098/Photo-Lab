package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DisplayFormatTest {
    private val seoul: ZoneId = ZoneId.of("Asia/Seoul")
    private val utc: ZoneId = ZoneId.of("UTC")

    private fun group(
        type: String = "A",
        memberIds: List<String> = listOf("v:1", "v:2", "v:3"),
        keep: String = "v:1",
        bytes: Map<String, Long> = mapOf("v:1" to 100L, "v:2" to 200L, "v:3" to 300L)
    ) = ReviewGroup(type, memberIds, keep, bytes)

    @Test fun formatsBytesAcrossUnits() {
        assertEquals("0 B", DisplayFormat.formatBytes(0))
        assertEquals("0 B", DisplayFormat.formatBytes(-5))
        assertEquals("512 B", DisplayFormat.formatBytes(512))
        assertEquals("1023 B", DisplayFormat.formatBytes(1023))
        assertEquals("1.0 KB", DisplayFormat.formatBytes(1024))
        assertEquals("3.5 MB", DisplayFormat.formatBytes(3_670_016))
        assertEquals("1.20 GB", DisplayFormat.formatBytes(1_288_490_189))
    }

    @Test fun reclaimableSumsBytesExceptRecommendedKeep() {
        val groups = listOf(
            group(),
            group(type = "B", memberIds = listOf("v:4", "v:5"), keep = "v:4", bytes = mapOf("v:4" to 10L, "v:5" to 1000L))
        )
        assertEquals(1500L, DisplayFormat.reclaimableBytes(groups))
        assertEquals(500L, DisplayFormat.reclaimableBytes(groups, "A"))
        assertEquals(1000L, DisplayFormat.reclaimableBytes(groups, "B"))
        assertEquals(0L, DisplayFormat.reclaimableBytes(emptyList()))
    }

    @Test fun bytesExceptUsesSelectedKeep() {
        val g = group()
        assertEquals(500L, DisplayFormat.bytesExcept(g, "v:1"))
        assertEquals(300L, DisplayFormat.bytesExcept(g, "v:3"))
    }

    @Test fun bytesForIdsLooksUpAcrossGroupsAndDeduplicates() {
        val groups = listOf(
            group(),
            group(type = "B", memberIds = listOf("v:4", "v:5"), keep = "v:4", bytes = mapOf("v:4" to 10L, "v:5" to 1000L))
        )
        assertEquals(1500L, DisplayFormat.bytesForIds(listOf("v:2", "v:3", "v:5", "v:5", "missing"), groups))
    }

    @Test fun folderLabelsMapKnownFolders() {
        assertEquals("카메라", DisplayFormat.folderLabel("DCIM/Camera/"))
        assertEquals("카메라", DisplayFormat.folderLabel("Camera"))
        assertEquals("스크린샷", DisplayFormat.folderLabel("DCIM/Screenshots/"))
        assertEquals("카카오톡", DisplayFormat.folderLabel("Pictures/KakaoTalk/"))
        assertEquals("다운로드", DisplayFormat.folderLabel("Download/"))
        assertEquals("왓츠앱", DisplayFormat.folderLabel("Android/media/com.whatsapp/WhatsApp/Media/WhatsApp Images/"))
        assertEquals("인스타그램", DisplayFormat.folderLabel("Pictures/Instagram/"))
        assertEquals("스냅챗", DisplayFormat.folderLabel("Snapchat"))
        assertEquals("텔레그램", DisplayFormat.folderLabel("Telegram"))
        assertEquals("밴드", DisplayFormat.folderLabel("NaverBand"))
        assertEquals("사진", DisplayFormat.folderLabel("Pictures/"))
        assertEquals("문서", DisplayFormat.folderLabel("Documents/"))
        assertEquals("동영상", DisplayFormat.folderLabel("Movies/"))
        assertEquals("DCIM", DisplayFormat.folderLabel("DCIM/"))
        assertEquals("기타", DisplayFormat.folderLabel(null))
        assertEquals("기타", DisplayFormat.folderLabel("   "))
        assertEquals("MyAlbum", DisplayFormat.folderLabel("Pictures/MyAlbum/"))
        assertEquals("카메라", DisplayFormat.folderLabel("DCIM/Camera/2026/"))
        assertEquals("ABCDEFGHIJKLM…", DisplayFormat.folderLabel("Pictures/ABCDEFGHIJKLMNOP/"))
    }

    @Test fun formatsDateAndDateTimeInGivenZone() {
        val millis = LocalDateTime.of(2026, 10, 12, 14, 31, 0).atZone(seoul).toInstant().toEpochMilli()
        assertEquals("2026-10-12", DisplayFormat.formatDate(millis, seoul))
        assertEquals("2026-10-12", DisplayFormat.formatDate(millis, utc))
        assertEquals("2026-10-12 14:31", DisplayFormat.formatDateTime(millis, seoul))
        assertEquals("", DisplayFormat.formatDate(null, seoul))
        assertEquals("", DisplayFormat.formatDate(0L, seoul))
        assertEquals("", DisplayFormat.formatDateTime(-1L, seoul))
    }

    @Test fun dateCrossesDayBoundaryByZone() {
        val millis = LocalDateTime.of(2026, 10, 12, 0, 30, 0).atZone(seoul).toInstant().toEpochMilli()
        assertEquals("2026-10-12", DisplayFormat.formatDate(millis, seoul))
        assertEquals("2026-10-11", DisplayFormat.formatDate(millis, utc))
    }

    @Test fun backupFileNameUsesLocalStamp() {
        val millis = LocalDateTime.of(2026, 12, 31, 19, 18, 0).atZone(seoul).toInstant().toEpochMilli()
        assertEquals("20261231-1918", DisplayFormat.fileStamp(millis, seoul))
        assertEquals("photolab-backup-20261231-1918.json", DisplayFormat.backupFileName(millis, seoul))
    }

    @Test fun metaLineAndFileNameHandleMissingFields() {
        val millis = LocalDateTime.of(2026, 10, 12, 9, 0, 0).atZone(seoul).toInstant().toEpochMilli()
        val meta = AssetDisplayMeta("IMG_0001.jpg", "DCIM/Camera/", 4032, 3024, 3_670_016L, millis)
        assertEquals("4032×3024 · 3.5 MB · 2026-10-12", DisplayFormat.metaLine(meta))
        assertEquals("IMG_0001.jpg", DisplayFormat.fileName(meta))
        assertEquals("", DisplayFormat.metaLine(null))
        assertEquals("이름 없는 사진", DisplayFormat.fileName(AssetDisplayMeta()))
        assertEquals("4032×3024", DisplayFormat.resolutionLabel(4032, 3024))
        assertEquals("", DisplayFormat.resolutionLabel(0, 3024))
        assertEquals("9,001", DisplayFormat.countLabel(9001))
    }

    @Test fun typesHaveKoreanLabels() {
        assertEquals("완전 중복", DisplayFormat.typeLabel("A"))
        assertEquals("변형 중복", DisplayFormat.typeLabel("B"))
        assertEquals("유사 사진", DisplayFormat.typeLabel("C"))
        assertEquals("완전", DisplayFormat.typeShortLabel("A"))
        assertEquals("변형", DisplayFormat.typeShortLabel("B"))
        assertEquals("유사", DisplayFormat.typeShortLabel("C"))
    }

    @Test fun videoTypeLabelsAndCheckedSimilarReclaimable() {
        assertEquals("동영상 중복", DisplayFormat.typeLabel("V"))
        assertEquals("동영상", DisplayFormat.typeShortLabel("V"))
        val c = ReviewGroup("C", listOf("v:1", "v:2", "v:3"), "v:1", mapOf("v:1" to 100L, "v:2" to 200L, "v:3" to 300L))
        val v = ReviewGroup("V", listOf("v:4", "v:5"), "v:4", mapOf("v:4" to 10L, "v:5" to 1000L))
        // Similar photos default to zero reclaimable; only explicitly checked photos count.
        assertEquals(0L, DisplayFormat.reclaimableBytes(listOf(c), "C"))
        val checked = c.copy(trashIds = setOf("v:2"))
        assertEquals(200L, DisplayFormat.reclaimableBytes(listOf(checked), "C"))
        // Hero total includes video duplicates (all except recommended) and only checked similar photos.
        assertEquals(1200L, DisplayFormat.reclaimableBytes(listOf(checked, v)))
        assertEquals(1000L, DisplayFormat.reclaimableBytes(listOf(checked, v), "V"))
    }

    @Test fun metaLineShowsVideoDurationFirst() {
        val meta = AssetDisplayMeta("VID.mp4", "DCIM/Camera/", 1920, 1080, 3_670_016L, null, 83_000L)
        assertEquals("01:23 · 1920×1080 · 3.5 MB", DisplayFormat.metaLine(meta))
        val long = AssetDisplayMeta("LONG.mp4", "", 3840, 2160, 1_288_490_189L, null, 3_723_000L)
        assertTrue(DisplayFormat.metaLine(long).startsWith("1:02:03 · 3840×2160 · 1.20 GB"))
    }
}
