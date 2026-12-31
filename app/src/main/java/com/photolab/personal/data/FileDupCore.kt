package com.photolab.personal.data

import java.util.Locale

// One regular file discovered through a user-picked SAF folder (ACTION_OPEN_DOCUMENT_TREE).
// `uri` is the document URI string, `relativePath` is the folder path inside the picked tree ("Download/sub/").
data class FileEntry(
    val uri: String,
    val name: String,
    val relativePath: String,
    val bytes: Long,
    val modifiedAt: Long,
    val mimeType: String = ""
) {
    val extension: String
        get() {
            val dot = name.lastIndexOf('.')
            if (dot <= 0 || dot >= name.length - 1) return ""
            val ext = name.substring(dot + 1).uppercase(Locale.US)
            return if (ext.length > 6) "" else ext
        }
}

data class FileDupGroup(val key: String, val keep: FileEntry, val members: List<FileEntry>) {
    val reclaimableBytes: Long get() = members.filter { it.uri != keep.uri }.sumOf { it.bytes }
}

// Pure Kotlin rules for duplicate regular files (SAF folder). No Android types so JVM tests cover it.
// Nothing here deletes anything: deletion is a separate, explicitly confirmed act in MainActivity.
object FileDupCore {
    private val copyNumber = Regex("\\(\\d+\\)")

    // First pass: only files sharing a positive size with at least one other file can be exact duplicates.
    fun sizeCandidates(entries: List<FileEntry>): List<FileEntry> =
        entries.filter { it.bytes > 0L }
            .groupBy { it.bytes }
            .values
            .filter { it.size > 1 }
            .flatten()
            .sortedWith(compareBy<FileEntry> { it.bytes }.thenBy { it.uri })

    // Copy markers in a name: "photo (1).jpg", "사진 복사본.jpg", "photo copy.jpg", "사진-복제.jpg".
    fun isCopyMarker(entry: FileEntry): Boolean {
        val n = entry.name.lowercase(Locale.US)
        if (copyNumber.containsMatchIn(n)) return true
        return n.contains("복사본") || n.contains("사본") || n.contains("copy") || n.contains("복제")
    }

    // Keep preference: original (no copy marker) > shorter path/name > newest modified date > stable URI.
    val KEEP_ORDER: Comparator<FileEntry> = Comparator { a, b ->
        var c = isCopyMarker(a).compareTo(isCopyMarker(b))
        if (c != 0) return@Comparator c
        c = (a.relativePath.length + a.name.length).compareTo(b.relativePath.length + b.name.length)
        if (c != 0) return@Comparator c
        c = b.modifiedAt.compareTo(a.modifiedAt)
        if (c != 0) return@Comparator c
        a.uri.compareTo(b.uri)
    }

    fun recommendKeep(members: List<FileEntry>): FileEntry = members.sortedWith(KEEP_ORDER).first()

    // Second pass: same positive size + same SHA-256 is a true duplicate group.
    fun groups(hashed: List<Pair<FileEntry, String>>): List<FileDupGroup> =
        hashed.filter { it.first.bytes > 0L && it.second.isNotBlank() }
            .groupBy { it.first.bytes to it.second }
            .values
            .filter { it.size > 1 }
            .map { rows ->
                val members = rows.map { it.first }.sortedWith(KEEP_ORDER)
                val hash = rows.first().second
                FileDupGroup(key = "${rows.first().first.bytes}:$hash", keep = members.first(), members = members)
            }
            .sortedWith(compareByDescending<FileDupGroup> { it.reclaimableBytes }.thenBy { it.key })

    // The kept URI chosen by the user, falling back to the recommended keep when the choice is stale.
    fun keepUri(group: FileDupGroup, kept: Map<String, String>): String =
        kept[group.key]?.takeIf { k -> group.members.any { it.uri == k } } ?: group.keep.uri

    // Files to delete inside one group: only explicitly checked URIs, and never the kept file.
    fun deleteCandidates(group: FileDupGroup, keepUri: String, checked: Set<String>): List<FileEntry> =
        group.members.filter { it.uri in checked && it.uri != keepUri }

    fun checkedToDelete(
        groups: List<FileDupGroup>,
        keepOf: (FileDupGroup) -> String,
        checked: Set<String>
    ): List<FileEntry> = groups.flatMap { deleteCandidates(it, keepOf(it), checked) }

    fun deleteBytes(
        groups: List<FileDupGroup>,
        keepOf: (FileDupGroup) -> String,
        checked: Set<String>
    ): Long = checkedToDelete(groups, keepOf, checked).sumOf { it.bytes }

    // Reclaimable bytes: every member except the kept file (default: the recommended keep).
    fun reclaimableBytes(
        groups: List<FileDupGroup>,
        keepOf: (FileDupGroup) -> String = { it.keep.uri }
    ): Long = groups.sumOf { g -> g.members.filter { it.uri != keepOf(g) }.sumOf { it.bytes } }

    // Groups after approved deletions: removed files disappear; groups with fewer than two members are dropped.
    // A kept file is never a delete candidate through checkedToDelete; if it happened anyway the next keep takes over.
    fun applyDeleted(groups: List<FileDupGroup>, removedUris: Collection<String>): List<FileDupGroup> {
        val removed = removedUris.toSet()
        return groups.mapNotNull { g ->
            val remaining = g.members.filter { it.uri !in removed }
            if (remaining.size < 2) return@mapNotNull null
            val keep = if (g.keep.uri !in removed) g.keep else recommendKeep(remaining)
            FileDupGroup(g.key, keep, remaining)
        }
    }
}
