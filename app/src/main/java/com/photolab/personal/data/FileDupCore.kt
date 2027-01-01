package com.photolab.personal.data

import java.net.URI
import java.util.Locale

// DEV15: where the all-files (MANAGE_EXTERNAL_STORAGE) duplicate scan looks.
// SAF (folder picker) is kept as an option for devices/providers where SAF still works.
enum class FileDupScope(val label: String, val description: String) {
    DOWNLOAD("Download 전체", "Download 폴더와 모든 하위 폴더를 검사합니다"),
    INTERNAL("내장 메모리 전체", "내장 메모리 전체를 검사합니다 · Android, .thumbnails, .Trash 등 시스템 폴더 자동 제외"),
    SAF("폴더 직접 선택", "파일 앱에서 고른 폴더만 검사합니다 (SAF)")
}

// Extension chips shown above the duplicate groups.
enum class DupFileCategory(val label: String) {
    ALL("전체"), DOCUMENT("문서"), IMAGE("이미지"), VIDEO("영상"), ARCHIVE("압축"), OTHER("기타")
}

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

    // ---- DEV15: all-files scan scope, system-folder exclusion and file:// deletion guards ----

    // Protected system folders (compared case-insensitively) plus every hidden folder (.thumbnails, .Trash, ...).
    private val SYSTEM_DIR_NAMES = setOf("android", "lost.dir", "system volume information")
    private val DOCUMENT_EXT = setOf(
        "PDF", "DOC", "DOCX", "XLS", "XLSX", "PPT", "PPTX", "HWP", "HWPX", "TXT", "MD", "CSV",
        "RTF", "ODT", "ODS", "ODP", "EPUB"
    )
    private val IMAGE_EXT = setOf(
        "JPG", "JPEG", "PNG", "GIF", "WEBP", "BMP", "HEIC", "HEIF", "SVG", "TIF", "TIFF", "DNG", "RAW", "AVIF"
    )
    private val VIDEO_EXT = setOf("MP4", "MKV", "AVI", "MOV", "WMV", "WEBM", "3GP", "M4V", "FLV", "TS", "MPG", "MPEG")
    private val ARCHIVE_EXT = setOf("ZIP", "RAR", "7Z", "TAR", "GZ", "BZ2", "XZ", "TGZ", "APK", "ISO", "JAR")

    // A folder name that must never be walked: Android/, Android/data, Android/obb, .thumbnails, .Trash, ...
    fun isExcludedDirName(name: String): Boolean {
        val n = name.lowercase(Locale.US)
        return n in SYSTEM_DIR_NAMES || n.startsWith(".")
    }

    // True when any segment of a relative path is a protected/system folder (e.g. "Android/data/").
    fun isExcludedPath(relativePath: String): Boolean =
        relativePath.replace('\\', '/').split('/').any { it.isNotEmpty() && it != "." && isExcludedDirName(it) }

    private fun normalizeAbsolute(path: String): String = path.replace('\\', '/').trimEnd('/')

    // Scope filter applied to every file discovered by the java.io.File walk.
    // DOWNLOAD accepts only files under the Download folder; INTERNAL accepts everything under the storage
    // root; both reject system folders (Android/data, .thumbnails, .Trash, ...). SAF paths are already
    // relative to the picked tree, so only the system-folder rule applies.
    fun isInScope(scope: FileDupScope, path: String, storageRoot: String, downloadRoot: String): Boolean {
        if (scope == FileDupScope.SAF) return path.isNotBlank() && !isExcludedPath(path)
        val abs = normalizeAbsolute(path)
        val root = normalizeAbsolute(
            when (scope) {
                FileDupScope.DOWNLOAD -> downloadRoot
                FileDupScope.INTERNAL -> storageRoot
                FileDupScope.SAF -> return false
            }
        )
        if (root.isEmpty() || !abs.startsWith("$root/")) return false
        val relative = abs.substring(root.length + 1)
        return relative.isNotEmpty() && !isExcludedPath(relative)
    }

    // file:// URIs come from java.io.File (all-files access); content:// URIs come from the SAF tree.
    fun filePathOf(uri: String): String? {
        if (!uri.startsWith("file://")) return null
        return runCatching { URI(uri.replace(" ", "%20")).path }.getOrNull()?.takeIf { it.isNotBlank() }
    }

    fun isFileUri(uri: String): Boolean = uri.startsWith("file://")

    // Final deletion guard shared by SAF content:// and all-files file:// entries: the confirmed list from
    // the two warning dialogs is intersected with files that are still explicitly checked and never the kept file.
    fun confirmedTargets(
        groups: List<FileDupGroup>,
        keepOf: (FileDupGroup) -> String,
        checked: Set<String>,
        requested: Collection<String>
    ): List<FileEntry> {
        val allowed = checkedToDelete(groups, keepOf, checked).associateBy { it.uri }
        return requested.distinct().mapNotNull { allowed[it] }
    }

    fun categoryOfExtension(extension: String): DupFileCategory = when (extension.uppercase(Locale.US)) {
        "" -> DupFileCategory.OTHER
        in DOCUMENT_EXT -> DupFileCategory.DOCUMENT
        in IMAGE_EXT -> DupFileCategory.IMAGE
        in VIDEO_EXT -> DupFileCategory.VIDEO
        in ARCHIVE_EXT -> DupFileCategory.ARCHIVE
        else -> DupFileCategory.OTHER
    }

    fun categoryOf(entry: FileEntry): DupFileCategory = categoryOfExtension(entry.extension)

    // Extension filter: keeps a whole group when any member matches the category (the kept file stays visible).
    fun filterGroups(groups: List<FileDupGroup>, category: DupFileCategory): List<FileDupGroup> =
        if (category == DupFileCategory.ALL) groups
        else groups.filter { g -> g.members.any { categoryOf(it) == category } }

    fun groupCategoryCounts(groups: List<FileDupGroup>): Map<DupFileCategory, Int> =
        DupFileCategory.values().associateWith { c -> filterGroups(groups, c).size }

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

    // DEV16: one-tap "보존 유지 · 나머지 전체 선택". Every member of the (optionally category-filtered)
    // groups is returned EXCEPT the kept file of each group — the kept URI can never be in the result,
    // whatever the caller passes or however the keep choice was made.
    fun selectAllNonKeep(
        groups: List<FileDupGroup>,
        category: DupFileCategory = DupFileCategory.ALL,
        keepOf: (FileDupGroup) -> String = { it.keep.uri }
    ): Set<String> = filterGroups(groups, category)
        .flatMap { g ->
            val keep = keepOf(g)
            g.members.filter { it.uri != keep }.map { it.uri }
        }
        .toSet()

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
