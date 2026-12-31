package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotBackupTest {
    private val ids = listOf("external_primary:19032", "external_primary:19033")
    private val bytes = mapOf(ids[0] to 3_670_016L, ids[1] to 3_600_000L)
    private val revs = mapOf(ids[0] to 111L, ids[1] to 222L)
    private val groupA = ReviewGroup("A", ids, ids[0], bytes, revs)
    private val groupB = ReviewGroup(
        "B",
        listOf("external_primary:5", "external_primary:6"),
        "external_primary:6",
        mapOf("external_primary:5" to 10L, "external_primary:6" to 20L),
        emptyMap()
    )
    private val meta = mapOf(
        ids[0] to AssetDisplayMeta("IMG_20261012_143155.jpg", "DCIM/Camera/", 4032, 3024, 3_670_016L, 1_791_792_660_000L),
        ids[1] to AssetDisplayMeta("사진 복사.png", "Pictures/KakaoTalk/", 1080, 2400, 3_600_000L, null)
    )

    private fun snapshot() = ReviewSnapshot(
        version = SnapshotBackup.CURRENT_VERSION,
        exportedAt = 1_800_000_000_000L,
        appVersion = "0.1.0-dev11",
        groups = listOf(groupA, groupB),
        selections = mapOf(groupA.key to ids[1], groupB.key to "external_primary:6"),
        meta = meta
    )

    private fun assertRejected(json: String, reasonPart: String? = null) {
        val result = SnapshotBackup.decode(json)
        assertTrue("expected rejection for: $json", result is SnapshotBackup.DecodeResult.Rejected)
        if (reasonPart != null) assertTrue((result as SnapshotBackup.DecodeResult.Rejected).reason.contains(reasonPart))
    }

    private fun groupJson(
        type: String = "A",
        idsJson: String = "[\"a:1\",\"a:2\"]",
        keep: String = "a:1",
        bytesJson: String = "{\"a:1\":1,\"a:2\":2}",
        extra: String = ""
    ) = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"$type","ids":$idsJson,"keep":"$keep","bytes":$bytesJson$extra}]}"""

    @Test fun roundTripPreservesGroupsSelectionsAndMeta() {
        val text = SnapshotBackup.encode(snapshot())
        val decoded = SnapshotBackup.decode(text)
        assertTrue(decoded is SnapshotBackup.DecodeResult.Success)
        val s = (decoded as SnapshotBackup.DecodeResult.Success).snapshot
        assertEquals(SnapshotBackup.CURRENT_VERSION, s.version)
        assertEquals(1_800_000_000_000L, s.exportedAt)
        assertEquals("0.1.0-dev11", s.appVersion)
        assertEquals(2, s.groups.size)
        assertEquals(groupA.key, s.groups[0].key)
        assertEquals(groupB.key, s.groups[1].key)
        assertEquals(ids, s.groups[0].ids)
        assertEquals(ids[0], s.groups[0].recommended)
        assertEquals(revs, s.groups[0].revisions)
        assertEquals(2, s.selections.size)
        assertEquals(ids[1], s.selections[groupA.key])
        assertEquals("external_primary:6", s.selections[groupB.key])
        assertEquals(meta[ids[0]], s.meta[ids[0]])
        assertEquals(meta[ids[1]], s.meta[ids[1]])
        assertNull(s.meta[ids[1]]?.takenAt)
    }

    @Test fun decodeAcceptsLegacyGroupWithoutRevOrMeta() {
        val json = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"A","ids":["external_primary:1","external_primary:2"],"keep":"external_primary:1","bytes":{"external_primary:1":100,"external_primary:2":200}}]}"""
        val decoded = SnapshotBackup.decode(json)
        assertTrue(decoded is SnapshotBackup.DecodeResult.Success)
        val s = (decoded as SnapshotBackup.DecodeResult.Success).snapshot
        assertEquals(1, s.groups.size)
        assertTrue(s.groups[0].revisions.isEmpty())
        assertTrue(s.selections.isEmpty())
        assertTrue(s.meta.isEmpty())
        val expectedKey = ReviewGroup.groupKey(
            "A",
            listOf("external_primary:1", "external_primary:2"),
            mapOf("external_primary:1" to 100L, "external_primary:2" to 200L),
            emptyMap()
        )
        assertEquals(expectedKey, s.groups[0].key)
    }

    @Test fun rejectsEmptyOrNonJsonOrForeignFiles() {
        assertRejected("   ", "비어")
        assertRejected("{not json", "JSON 형식")
        assertRejected("[]", "JSON 형식")
        assertRejected("{\"format\":\"photolab.review.backup\",\"version\":1}", "그룹 목록")
        assertRejected("{\"format\":\"other.app\",\"version\":1,\"groups\":[]}", "Photo Lab 백업")
        assertRejected("{\"version\":1,\"groups\":[]}", "Photo Lab 백업")
        assertRejected("{\"format\":\"photolab.review.backup\",\"version\":1,\"groups\":[]}", "결과가 없습니다")
    }

    @Test fun rejectsUnsupportedOrMissingVersion() {
        val json = """{"format":"photolab.review.backup","version":99,"groups":[]}"""
        assertRejected(json, "버전")
        val missing = """{"format":"photolab.review.backup","groups":[]}"""
        assertRejected(missing, "버전")
        val stringVersion = """{"format":"photolab.review.backup","version":"1","groups":[]}"""
        assertRejected(stringVersion, "버전")
    }

    @Test fun rejectsCorruptedGroups() {
        assertRejected(groupJson(keep = "a:9"), "그룹 데이터")
        assertRejected(groupJson(idsJson = "[\"a:1\",\"a:1\"]"), "그룹 데이터")
        assertRejected(groupJson(idsJson = "[\"a:1\"]", keep = "a:1", bytesJson = "{\"a:1\":1}"), "그룹 데이터")
        assertRejected(groupJson(bytesJson = "{\"a:1\":1}"), "그룹 데이터")
        assertRejected(groupJson(bytesJson = "{\"a:1\":1,\"a:2\":-2}"), "그룹 데이터")
        assertRejected(groupJson(type = "Z"), "그룹 유형")
        assertRejected(groupJson(idsJson = "[\"a:1\",2]"), "그룹 데이터")
        assertRejected(groupJson(idsJson = "\"a:1\""), "그룹 데이터")
        assertRejected(groupJson(extra = ",\"rev\":{\"a:1\":\"x\"}"), "그룹 데이터")
        assertRejected(groupJson(extra = ",\"rev\":\"bad\""), "그룹 데이터")
    }

    @Test fun dropsUnknownOrInvalidSelections() {
        val valid = SnapshotBackup.encode(
            ReviewSnapshot(groups = listOf(groupA), selections = mapOf(groupA.key to ids[1], "deadbeef" to ids[0]))
        )
        val decoded = SnapshotBackup.decode(valid) as SnapshotBackup.DecodeResult.Success
        assertEquals(mapOf(groupA.key to ids[1]), decoded.snapshot.selections)

        val key = ReviewGroup.groupKey("A", listOf("a:1", "a:2"), mapOf("a:1" to 1L, "a:2" to 2L), emptyMap())
        val bad = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"A","ids":["a:1","a:2"],"keep":"a:1","bytes":{"a:1":1,"a:2":2}}],"selections":{"$key":"a:9"}}"""
        val s = (SnapshotBackup.decode(bad) as SnapshotBackup.DecodeResult.Success).snapshot
        assertTrue(s.selections.isEmpty())
    }

    @Test fun rejectsWrongTypedSelectionsOrMeta() {
        val key = ReviewGroup.groupKey("A", listOf("a:1", "a:2"), mapOf("a:1" to 1L, "a:2" to 2L), emptyMap())
        val badSelection = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"A","ids":["a:1","a:2"],"keep":"a:1","bytes":{"a:1":1,"a:2":2}}],"selections":{"$key":123}}"""
        assertRejected(badSelection, "선택 데이터")
        val badMeta = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"A","ids":["a:1","a:2"],"keep":"a:1","bytes":{"a:1":1,"a:2":2}}],"meta":{"a:1":"broken"}}"""
        assertRejected(badMeta, "메타데이터")
        val badTaken = """{"format":"photolab.review.backup","version":1,"groups":[{"type":"A","ids":["a:1","a:2"],"keep":"a:1","bytes":{"a:1":1,"a:2":2}}],"meta":{"a:1":{"name":"x","takenAt":"y"}}}"""
        assertRejected(badTaken, "메타데이터")
    }

    @Test fun escapesSpecialCharactersInStrings() {
        val g = ReviewGroup("C", listOf("v:1", "v:2"), "v:1", mapOf("v:1" to 1L, "v:2" to 2L))
        val name = "line\nbreak\t\"quote\"\\slash\u0001.jpg"
        val weird = ReviewSnapshot(groups = listOf(g), meta = mapOf("v:1" to AssetDisplayMeta(name, "폴더/경로", 10, 20, 30, 40)))
        val decoded = SnapshotBackup.decode(SnapshotBackup.encode(weird))
        assertTrue(decoded is SnapshotBackup.DecodeResult.Success)
        val s = (decoded as SnapshotBackup.DecodeResult.Success).snapshot
        assertEquals(name, s.meta["v:1"]?.name)
        assertEquals("폴더/경로", s.meta["v:1"]?.folder)
        assertEquals(40L, s.meta["v:1"]?.takenAt)
    }

    @Test fun rejectsDeeplyNestedJson() {
        val deep = "{\"a\":" + "[".repeat(40) + "]".repeat(40) + "}"
        assertRejected(deep, "JSON 형식")
        assertFalse(deep.isEmpty())
    }
}
