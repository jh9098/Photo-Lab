package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FileDupCoreTest {

    private fun file(
        uri: String,
        name: String = uri.substringAfterLast('/'),
        path: String = "Download/",
        bytes: Long = 1000L,
        modifiedAt: Long = 1_700_000_000_000L,
        mime: String = "application/octet-stream"
    ) = FileEntry(uri, name, path, bytes, modifiedAt, mime)

    @Test fun sizeCandidatesKeepOnlySharedPositiveSizes() {
        val entries = listOf(
            file("u/1", bytes = 500),
            file("u/2", bytes = 500),
            file("u/3", bytes = 700),
            file("u/4", bytes = 900),
            file("u/5", bytes = 900),
            file("u/6", bytes = 900),
            file("u/7", bytes = 0),
            file("u/8", bytes = 0),
            file("u/9", bytes = 100)
        )
        val candidates = FileDupCore.sizeCandidates(entries)
        assertEquals(listOf("u/1", "u/2", "u/4", "u/5", "u/6"), candidates.map { it.uri })
        assertEquals(emptyList<FileEntry>(), FileDupCore.sizeCandidates(emptyList()))
        // 0-byte files never pair up.
        assertEquals(emptyList<FileEntry>(), FileDupCore.sizeCandidates(listOf(file("u/a", bytes = 0), file("u/b", bytes = 0))))
    }

    @Test fun groupsRequireSameSizeAndSameSha256() {
        val a = file("u/1", "photo.jpg", bytes = 1000)
        val b = file("u/2", "photo (1).jpg", bytes = 1000)
        val c = file("u/3", "other.jpg", bytes = 1000)
        val d = file("u/4", "photo.jpg", path = "Pictures/", bytes = 1000)
        val diffSize = file("u/5", "photo.jpg", bytes = 2000)
        val hashed = listOf(
            a to "hash-a",
            b to "hash-a",
            c to "hash-b",
            d to "hash-a",
            diffSize to "hash-a"
        )
        val groups = FileDupCore.groups(hashed)
        assertEquals(1, groups.size)
        assertEquals("1000:hash-a", groups[0].key)
        assertEquals(setOf("u/1", "u/2", "u/4"), groups[0].members.map { it.uri }.toSet())
        assertEquals(3, groups[0].members.size)
        // 0-byte rows and blank hashes are ignored even if repeated.
        assertTrue(FileDupCore.groups(listOf(file("u/x", bytes = 0) to "h", file("u/y", bytes = 0) to "h")).isEmpty())
        assertTrue(FileDupCore.groups(listOf(file("u/x") to "", file("u/y") to "")).isEmpty())
    }

    @Test fun keepPrefersOriginalWithoutCopyMarker() {
        // "photo (1).jpg" is newer but has a copy marker, so the original wins.
        val original = file("u/orig", "photo.jpg", modifiedAt = 1_000L)
        val numbered = file("u/copy1", "photo (1).jpg", modifiedAt = 9_000L)
        val koreanCopy = file("u/copy2", "photo 복사본.jpg", modifiedAt = 9_000L)
        val englishCopy = file("u/copy3", "photo copy.jpg", modifiedAt = 9_000L)
        val group = FileDupCore.groups(listOf(original to "h", numbered to "h", koreanCopy to "h", englishCopy to "h")).single()
        assertEquals("u/orig", group.keep.uri)

        assertTrue(FileDupCore.isCopyMarker(numbered))
        assertTrue(FileDupCore.isCopyMarker(koreanCopy))
        assertTrue(FileDupCore.isCopyMarker(englishCopy))
        assertFalse(FileDupCore.isCopyMarker(original))
    }

    @Test fun keepPrefersShorterPathThenNewerThenStableUri() {
        // Same name and no copy marker: shorter path (root folder) wins even when older.
        val nested = file("u/nested", "report.pdf", path = "Download/work/2025/backup/", modifiedAt = 9_000L)
        val root = file("u/root", "report.pdf", path = "Download/", modifiedAt = 1_000L)
        val group = FileDupCore.groups(listOf(nested to "h", root to "h")).single()
        assertEquals("u/root", group.keep.uri)

        // Same path and name: the newer file is kept.
        val older = file("u/a", "report.pdf", path = "Download/", modifiedAt = 1_000L)
        val newer = file("u/b", "report.pdf", path = "Download/", modifiedAt = 5_000L)
        assertEquals("u/b", FileDupCore.groups(listOf(older to "h", newer to "h")).single().keep.uri)

        // Same path, name, modified: the stable URI breaks the tie.
        val t1 = file("u/z", "report.pdf", modifiedAt = 5_000L)
        val t2 = file("u/a", "report.pdf", modifiedAt = 5_000L)
        assertEquals("u/a", FileDupCore.groups(listOf(t1 to "h", t2 to "h")).single().keep.uri)
    }

    @Test fun keepUriFallsBackToRecommendedWhenChoiceIsStale() {
        val a = file("u/1", "a.jpg")
        val b = file("u/2", "a (1).jpg")
        val group = FileDupCore.groups(listOf(a to "h", b to "h")).single()
        assertEquals("u/1", FileDupCore.keepUri(group, emptyMap()))
        assertEquals("u/2", FileDupCore.keepUri(group, mapOf(group.key to "u/2")))
        // Unknown member URI falls back to the recommended keep.
        assertEquals("u/1", FileDupCore.keepUri(group, mapOf(group.key to "u/gone")))
    }

    @Test fun deleteCandidatesOnlyExplicitlyCheckedAndNeverKept() {
        val a = file("u/1", "a.jpg", bytes = 1000)
        val b = file("u/2", "a (1).jpg", bytes = 1000)
        val c = file("u/3", "a (2).jpg", bytes = 1000)
        val groups = FileDupCore.groups(listOf(a to "h", b to "h", c to "h"))
        val group = groups.single()
        val keepOf: (FileDupGroup) -> String = { FileDupCore.keepUri(it, emptyMap()) }

        // Default: nothing checked -> nothing to delete.
        assertTrue(FileDupCore.checkedToDelete(groups, keepOf, emptySet()).isEmpty())
        assertEquals(0L, FileDupCore.deleteBytes(groups, keepOf, emptySet()))

        // Checking the kept file is ignored; only the other checked files remain.
        val checked = setOf("u/1", "u/3")
        val toDelete = FileDupCore.checkedToDelete(groups, keepOf, checked)
        assertEquals(listOf("u/3"), toDelete.map { it.uri })
        assertEquals(1000L, FileDupCore.deleteBytes(groups, keepOf, checked))

        // When the user picks u/2 as keep, checking u/2 is ignored as well.
        val keepOf2: (FileDupGroup) -> String = { FileDupCore.keepUri(it, mapOf(group.key to "u/2")) }
        assertEquals(listOf("u/1"), FileDupCore.checkedToDelete(groups, keepOf2, setOf("u/1", "u/2")).map { it.uri })
        assertEquals(2000L, FileDupCore.reclaimableBytes(groups) { "u/2" })
    }

    @Test fun reclaimableBytesAndApplyDeleted() {
        val a = file("u/1", "a.jpg", bytes = 1000)
        val b = file("u/2", "a (1).jpg", bytes = 1000)
        val e = file("u/3", "a (2).jpg", bytes = 1000)
        val c = file("u/c1", "b.jpg", bytes = 3000)
        val d = file("u/c2", "b copy.jpg", bytes = 3000)
        val groups = FileDupCore.groups(listOf(a to "h1", b to "h1", e to "h1", c to "h2", d to "h2"))
        assertEquals(2, groups.size)
        // Sorted by reclaimable bytes desc: the 3000-byte group first.
        assertEquals("u/c1", groups[0].keep.uri)
        assertEquals(5000L, FileDupCore.reclaimableBytes(groups))
        assertEquals(3000L, groups[0].reclaimableBytes)

        // Deleting one of a two-file group drops the group; deleting from a three-file group keeps it.
        val afterOne = FileDupCore.applyDeleted(groups, listOf("u/c2"))
        assertEquals(1, afterOne.size)
        assertEquals(setOf("u/1", "u/2", "u/3"), afterOne[0].members.map { it.uri }.toSet())
        val afterGroup = FileDupCore.applyDeleted(groups, listOf("u/c1", "u/c2"))
        assertEquals(1, afterGroup.size)
        assertEquals("u/1", afterGroup[0].keep.uri)
        // If a kept file disappears (should not happen via UI), the next recommended member takes over.
        val afterKeep = FileDupCore.applyDeleted(groups, listOf("u/1"))
        val remainingH1 = afterKeep.first { it.key == "1000:h1" }
        assertEquals(setOf("u/2", "u/3"), remainingH1.members.map { it.uri }.toSet())
        assertEquals("u/2", remainingH1.keep.uri)
        assertTrue(FileDupCore.applyDeleted(groups, listOf("u/1", "u/2", "u/3", "u/c1", "u/c2")).isEmpty())
    }

    @Test fun extensionBadgeIsUppercaseAndBounded() {
        assertEquals("JPG", file("u/1", "photo.jpg").extension)
        assertEquals("PDF", file("u/2", "report.final.PDF").extension)
        assertEquals("", file("u/3", "README").extension)
        assertEquals("", file("u/4", ".hidden").extension)
        assertEquals("", file("u/5", "trailing.").extension)
        assertEquals("", file("u/6", "photo.longextension").extension)
    }
}
