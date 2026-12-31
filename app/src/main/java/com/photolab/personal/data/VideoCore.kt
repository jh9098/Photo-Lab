package com.photolab.personal.data

import java.util.Locale

// One video row from MediaStore (read-only). `takenAt` is the raw DATE_TAKEN (null when unknown);
// `modifiedAt` is DATE_MODIFIED in milliseconds. `revision` is GENERATION_MODIFIED on API 30+.
data class VideoItem(
    val id: String,
    val bytes: Long,
    val name: String = "",
    val folder: String = "",
    val durationMs: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val takenAt: Long? = null,
    val modifiedAt: Long = 0L,
    val revision: Long = 0L,
    val camera: Boolean = false,
    val infoComplete: Boolean = false
)

data class VideoGroup(val hash: String, val keep: VideoItem, val members: List<VideoItem>) {
    val potentialBytes: Long get() = members.filter { it.id != keep.id }.sumOf { it.bytes }
}

// Pure Kotlin video duplicate rules: first-pass same-size filter, then SHA-256 (size + hash) grouping.
// Kept free of Android types so JVM tests cover it.
object VideoCore {
    // First pass: only videos sharing a positive size with at least one other video can be exact duplicates.
    fun sizeCandidates(items: List<VideoItem>): List<VideoItem> =
        items.filter { it.bytes > 0L }
            .groupBy { it.bytes }
            .values
            .filter { it.size > 1 }
            .flatten()
            .sortedWith(compareBy<VideoItem> { it.bytes }.thenBy { it.id })

    // Second pass: same size + same SHA-256 is a true duplicate. Keep preference: complete metadata,
    // DCIM/Camera original, newer taken date, then stable ID.
    fun groups(hashed: List<Pair<VideoItem, String>>): List<VideoGroup> =
        hashed.groupBy { it.first.bytes to it.second }
            .values
            .filter { it.size > 1 }
            .map { rows ->
                val members = rows.map { it.first }.sortedWith(
                    compareByDescending<VideoItem> { it.infoComplete }
                        .thenByDescending { it.camera }
                        .thenByDescending { it.takenAt ?: Long.MIN_VALUE }
                        .thenBy { it.id }
                )
                VideoGroup(rows.first().second, members.first(), members)
            }
            .sortedBy { it.keep.id }

    // "00:00", "01:23", "1:02:03"
    fun formatDuration(durationMs: Long): String {
        if (durationMs <= 0L) return "00:00"
        val totalSeconds = durationMs / 1000L
        val seconds = totalSeconds % 60L
        val minutes = (totalSeconds / 60L) % 60L
        val hours = totalSeconds / 3600L
        return if (hours > 0L) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }
}

fun VideoItem.toDisplayMeta(): AssetDisplayMeta = AssetDisplayMeta(
    name = name,
    folder = folder,
    width = width,
    height = height,
    bytes = bytes,
    takenAt = takenAt ?: modifiedAt.takeIf { it > 0L },
    durationMs = durationMs
)
