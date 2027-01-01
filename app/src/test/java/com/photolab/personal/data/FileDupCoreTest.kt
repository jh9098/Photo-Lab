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

    // ---- DEV15: all-files access scope, system-folder exclusion, file:// deletion guard, category chips ----

    @Test fun excludesSystemFoldersAndHiddenCaches() {
        // Protected system folders (case-insensitive) and hidden folders are never walked.
        assertTrue(FileDupCore.isExcludedDirName("Android"))
        assertTrue(FileDupCore.isExcludedDirName("android"))
        assertTrue(FileDupCore.isExcludedDirName("ANDROID"))
        assertTrue(FileDupCore.isExcludedDirName(".thumbnails"))
        assertTrue(FileDupCore.isExcludedDirName(".Trash"))
        assertTrue(FileDupCore.isExcludedDirName(".cache"))
        assertTrue(FileDupCore.isExcludedDirName("LOST.DIR"))
        assertFalse(FileDupCore.isExcludedDirName("Download"))
        assertFalse(FileDupCore.isExcludedDirName("Documents"))
        assertFalse(FileDupCore.isExcludedDirName("Pictures"))
        assertFalse(FileDupCore.isExcludedDirName("DCIM"))

        // Any protected segment in a relative path excludes it (Android/data, Android/obb, .thumbnails, .Trash).
        assertTrue(FileDupCore.isExcludedPath("Android/"))
        assertTrue(FileDupCore.isExcludedPath("Android/data/"))
        assertTrue(FileDupCore.isExcludedPath("Android/data/com.app/files/a.bin"))
        assertTrue(FileDupCore.isExcludedPath("Android/obb/"))
        assertTrue(FileDupCore.isExcludedPath(".thumbnails/"))
        assertTrue(FileDupCore.isExcludedPath("DCIM/.thumbnails/1.jpg"))
        assertTrue(FileDupCore.isExcludedPath(".Trash/old.pdf"))
        assertFalse(FileDupCore.isExcludedPath("Download/sub/"))
        assertFalse(FileDupCore.isExcludedPath("DCIM/Camera/"))
        assertFalse(FileDupCore.isExcludedPath("Documents/android-notes/"))
        assertFalse(FileDupCore.isExcludedPath(""))
    }

    @Test fun scopeFilterAcceptsOnlyDownloadOrWholeInternalStorage() {
        val storage = "/storage/emulated/0"
        val download = "/storage/emulated/0/Download"

        // Download scope: only files below Download/ (not Documents, not a look-alike sibling).
        assertTrue(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Download/a.pdf", storage, download))
        assertTrue(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Download/sub/deep/a.pdf", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Documents/a.pdf", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Downloads/a.pdf", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Download", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Download/.thumbnails/a.jpg", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.DOWNLOAD, "/storage/emulated/0/Download/Android/data/a.bin", storage, download))

        // Internal storage scope: everything under the root except system folders.
        assertTrue(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/DCIM/Camera/a.jpg", storage, download))
        assertTrue(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/Documents/report.pdf", storage, download))
        assertTrue(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/Download/a.pdf", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/Android/data/a.bin", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/Android/obb/a.obb", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/DCIM/.thumbnails/1.jpg", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/.Trash/old.pdf", storage, download))
        // SD card / other volume is outside the internal storage root.
        assertFalse(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/ABCD-1234/a.pdf", storage, download))
        // Trailing slash on the root is normalized.
        assertTrue(FileDupCore.isInScope(FileDupScope.INTERNAL, "/storage/emulated/0/Documents/a.pdf", "$storage/", "$download/"))

        // SAF scope: paths are already relative to the picked tree; only the system-folder rule applies.
        assertTrue(FileDupCore.isInScope(FileDupScope.SAF, "sub/a.pdf", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.SAF, "Android/data/a.bin", storage, download))
        assertFalse(FileDupCore.isInScope(FileDupScope.SAF, "", storage, download))
    }

    @Test fun fileUriPathAndConfirmedTargetsNeverIncludeKeptOrUnchecked() {
        // file:// (all-files scan) paths are decoded; content:// (SAF) returns null.
        assertEquals("/storage/emulated/0/Download/a b.pdf", FileDupCore.filePathOf("file:///storage/emulated/0/Download/a%20b.pdf"))
        assertEquals("/storage/emulated/0/Download/x.zip", FileDupCore.filePathOf("file:///storage/emulated/0/Download/x.zip"))
        assertEquals(null, FileDupCore.filePathOf("content://com.android.externalstorage.documents/tree/primary%3ADownload/document/primary%3ADownload%2Fa.pdf"))
        assertTrue(FileDupCore.isFileUri("file:///storage/emulated/0/Download/x"))
        assertFalse(FileDupCore.isFileUri("content://media/external/images/media/1"))

        val a = file("file:///storage/emulated/0/Download/a.pdf", "a.pdf", "", bytes = 1000)
        val b = file("file:///storage/emulated/0/Download/a (1).pdf", "a (1).pdf", "", bytes = 1000)
        val c = file("file:///storage/emulated/0/Download/sub/a (2).pdf", "a (2).pdf", "sub/", bytes = 1000)
        val d = file("content://tree/doc/d", "a copy.pdf", "", bytes = 1000)
        val groups = FileDupCore.groups(listOf(a to "h", b to "h", c to "h", d to "h"))
        val group = groups.single()
        assertEquals("file:///storage/emulated/0/Download/a.pdf", group.keep.uri)
        val keepOf: (FileDupGroup) -> String = { FileDupCore.keepUri(it, emptyMap()) }

        // Requested list includes the kept file, an unchecked file and a non-member → only checked non-kept remain.
        val requested = listOf(a.uri, b.uri, d.uri, "file:///storage/emulated/0/Download/gone.pdf")
        val checked = setOf(b.uri, c.uri, a.uri)
        val targets = FileDupCore.confirmedTargets(groups, keepOf, checked, requested)
        assertEquals(listOf(b.uri), targets.map { it.uri })
        // Duplicates in the request are collapsed.
        assertEquals(listOf(c.uri), FileDupCore.confirmedTargets(groups, keepOf, checked, listOf(c.uri, c.uri)).map { it.uri })
        // Default (nothing checked) → nothing deletable even if requested.
        assertTrue(FileDupCore.confirmedTargets(groups, keepOf, emptySet(), listOf(a.uri, b.uri, c.uri, d.uri)).isEmpty())
        // When the user switches keep to b, a becomes deletable only when checked.
        val keepB: (FileDupGroup) -> String = { FileDupCore.keepUri(it, mapOf(group.key to b.uri)) }
        assertEquals(listOf(a.uri), FileDupCore.confirmedTargets(groups, keepB, setOf(a.uri, b.uri), listOf(a.uri, b.uri)).map { it.uri })
    }

    @Test fun extensionCategoriesAndGroupFilter() {
        assertEquals(DupFileCategory.DOCUMENT, FileDupCore.categoryOf(file("u/1", "report.pdf")))
        assertEquals(DupFileCategory.DOCUMENT, FileDupCore.categoryOf(file("u/2", "notes.TXT")))
        assertEquals(DupFileCategory.DOCUMENT, FileDupCore.categoryOf(file("u/3", "form.hwp")))
        assertEquals(DupFileCategory.IMAGE, FileDupCore.categoryOf(file("u/4", "photo.JPG")))
        assertEquals(DupFileCategory.IMAGE, FileDupCore.categoryOf(file("u/5", "pic.heic")))
        assertEquals(DupFileCategory.VIDEO, FileDupCore.categoryOf(file("u/6", "clip.mp4")))
        assertEquals(DupFileCategory.VIDEO, FileDupCore.categoryOf(file("u/7", "movie.MKV")))
        assertEquals(DupFileCategory.ARCHIVE, FileDupCore.categoryOf(file("u/8", "bundle.zip")))
        assertEquals(DupFileCategory.ARCHIVE, FileDupCore.categoryOf(file("u/9", "app.apk")))
        assertEquals(DupFileCategory.OTHER, FileDupCore.categoryOf(file("u/10", "data.bin")))
        assertEquals(DupFileCategory.OTHER, FileDupCore.categoryOf(file("u/11", "README")))

        val pdf1 = file("u/p1", "report.pdf", bytes = 100)
        val pdf2 = file("u/p2", "report (1).pdf", bytes = 100)
        val img1 = file("u/i1", "photo.jpg", bytes = 200)
        val img2 = file("u/i2", "photo (1).jpg", bytes = 200)
        val bin1 = file("u/b1", "data.bin", bytes = 300)
        val bin2 = file("u/b2", "data (1).bin", bytes = 300)
        val groups = FileDupCore.groups(listOf(pdf1 to "h1", pdf2 to "h1", img1 to "h2", img2 to "h2", bin1 to "h3", bin2 to "h3"))

        assertEquals(3, FileDupCore.filterGroups(groups, DupFileCategory.ALL).size)
        assertEquals(1, FileDupCore.filterGroups(groups, DupFileCategory.DOCUMENT).size)
        assertEquals(setOf(pdf1.uri, pdf2.uri), FileDupCore.filterGroups(groups, DupFileCategory.DOCUMENT).single().members.map { it.uri }.toSet())
        assertEquals(1, FileDupCore.filterGroups(groups, DupFileCategory.IMAGE).size)
        assertTrue(FileDupCore.filterGroups(groups, DupFileCategory.VIDEO).isEmpty())
        assertTrue(FileDupCore.filterGroups(groups, DupFileCategory.ARCHIVE).isEmpty())
        assertEquals(1, FileDupCore.filterGroups(groups, DupFileCategory.OTHER).size)

        val counts = FileDupCore.groupCategoryCounts(groups)
        assertEquals(3, counts[DupFileCategory.ALL])
        assertEquals(1, counts[DupFileCategory.DOCUMENT])
        assertEquals(1, counts[DupFileCategory.IMAGE])
        assertEquals(0, counts[DupFileCategory.VIDEO])
        assertEquals(1, counts[DupFileCategory.OTHER])
        // A group whose keep is one category but another member has the same bytes still matches by any member.
        val mixedA = file("u/m1", "archive.zip", bytes = 500)
        val mixedB = file("u/m2", "archive (1).txt", bytes = 500)
        val mixed = FileDupCore.groups(listOf(mixedA to "h4", mixedB to "h4")).single()
        assertEquals(1, FileDupCore.filterGroups(listOf(mixed), DupFileCategory.DOCUMENT).size)
        assertEquals(1, FileDupCore.filterGroups(listOf(mixed), DupFileCategory.ARCHIVE).size)
        assertTrue(FileDupCore.filterGroups(emptyList(), DupFileCategory.ALL).isEmpty())
    }

    // ---- DEV16: 보존 유지 · 나머지 전체 선택 ----

    @Test fun selectAllNonKeepNeverIncludesKeptFiles() {
        val a1 = file("u/a1", "a.pdf", bytes = 1000)
        val a2 = file("u/a2", "a (1).pdf", bytes = 1000)
        val a3 = file("u/a3", "a (2).pdf", bytes = 1000)
        val v1 = file("u/v1", "clip.mp4", bytes = 5000)
        val v2 = file("u/v2", "clip (1).mp4", bytes = 5000)
        val groups = FileDupCore.groups(
            listOf(a1 to "hap", a2 to "hap", a3 to "hap", v1 to "hvp", v2 to "hvp")
        )
        assertEquals(2, groups.size)
        val pdfGroup = groups.first { it.key == "1000:hap" }
        val videoGroup = groups.first { it.key == "5000:hvp" }
        assertEquals("u/a1", pdfGroup.keep.uri)
        assertEquals("u/v1", videoGroup.keep.uri)

        // Default recommended keeps: every other member is selected, the keeps are never in the set.
        val all = FileDupCore.selectAllNonKeep(groups)
        assertEquals(setOf("u/a2", "u/a3", "u/v2"), all)
        assertFalse("u/a1" in all)
        assertFalse("u/v1" in all)

        // Category filter: only groups of that extension category are selected.
        assertEquals(setOf("u/a2", "u/a3"), FileDupCore.selectAllNonKeep(groups, DupFileCategory.DOCUMENT))
        assertEquals(setOf("u/v2"), FileDupCore.selectAllNonKeep(groups, DupFileCategory.VIDEO))
        assertTrue(FileDupCore.selectAllNonKeep(groups, DupFileCategory.IMAGE).isEmpty())
        assertTrue(FileDupCore.selectAllNonKeep(emptyList()).isEmpty())

        // The user's own keep choice is respected: choosing a2 as keep selects a1 and a3 instead, never a2.
        val keepOf: (FileDupGroup) -> String = { g -> if (g.key == "1000:hap") "u/a2" else g.keep.uri }
        val custom = FileDupCore.selectAllNonKeep(groups, DupFileCategory.ALL, keepOf)
        assertEquals(setOf("u/a1", "u/a3", "u/v2"), custom)
        assertFalse("u/a2" in custom)
        assertFalse("u/v1" in custom)

        // End-to-end guard: feeding the whole selection into the delete rules never yields a kept file,
        // and a stale keepless request (containing keeps) still resolves to the selected non-keeps only.
        val toDelete = FileDupCore.checkedToDelete(groups, keepOf, custom)
        assertEquals(setOf("u/a1", "u/a3", "u/v2"), toDelete.map { it.uri }.toSet())
        val guarded = FileDupCore.confirmedTargets(groups, keepOf, custom, listOf("u/a1", "u/a2", "u/a3", "u/v1", "u/v2"))
        assertEquals(setOf("u/a1", "u/a3", "u/v2"), guarded.map { it.uri }.toSet())
        assertEquals(1000L + 1000L + 5000L, toDelete.sumOf { it.bytes })
    }
}
