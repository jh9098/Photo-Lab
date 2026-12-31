package com.photolab.personal.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

data class VideoResult(
    val groups: List<VideoGroup>,
    val errors: Int,
    val processed: Int,
    val scanned: Int,
    val permissionDenied: Boolean = false,
    val listChanged: Boolean = false
)

// Read-only MediaStore video scan (READ_MEDIA_VIDEO on API 33+, legacy READ_EXTERNAL_STORAGE below).
// First pass keeps only videos sharing a positive file size; second pass verifies true duplicates with
// streaming SHA-256 (ExactCore.digest) and before/after metadata checks. Never modifies or deletes files.
class VideoAnalyzer(private val context: Context) {

    suspend fun analyze(checkAllowed: () -> Boolean, progress: suspend (Int, Int) -> Unit): VideoResult = withContext(Dispatchers.IO) {
        try {
            analyzeInternal(checkAllowed, progress)
        } catch (e: SecurityException) {
            // Video permission was revoked mid-scan: photo results must still finish normally.
            VideoResult(emptyList(), 0, 0, 0, permissionDenied = true)
        }
    }

    private suspend fun analyzeInternal(checkAllowed: () -> Boolean, progress: suspend (Int, Int) -> Unit): VideoResult {
        val resolver = context.contentResolver
        val volumes = MediaStore.getExternalVolumeNames(context).sorted()
        fun versions() = volumes.associateWith { if (Build.VERSION.SDK_INT >= 30) MediaStore.getVersion(context, it) else MediaStore.getVersion(context) }
        fun generations() = if (Build.VERSION.SDK_INT >= 30) volumes.associateWith { MediaStore.getGeneration(context, it) } else emptyMap()
        val initialVersions = versions()
        val initialGenerations = generations()
        fun collectionStatus(): CollectionChangePolicy.Status {
            val current = MediaStore.getExternalVolumeNames(context).sorted()
            if (current != volumes) return CollectionChangePolicy.Status.VOLUMES_CHANGED
            return CollectionChangePolicy.evaluate(volumes, current, initialVersions, versions(), initialGenerations, generations())
        }
        val ctx = currentCoroutineContext()
        fun check() {
            ctx.ensureActive()
            if (!checkAllowed()) throw SecurityException("동영상 권한 변경")
        }

        val columns = mutableListOf("_id", "_display_name", "relative_path", "_size", "date_modified", "datetaken", "duration", "width", "height")
        if (Build.VERSION.SDK_INT >= 30) columns.addAll(listOf("generation_added", "generation_modified"))
        val items = ArrayList<VideoItem>()
        val uriById = HashMap<String, Uri>()
        for (volume in volumes) {
            check()
            val base = MediaStore.Video.Media.getContentUri(volume)
            val selection = if (Build.VERSION.SDK_INT >= 30) "is_pending=0 AND is_trashed=0" else "is_pending=0"
            val cursor = resolver.query(base, columns.toTypedArray(), selection, null, "_id ASC") ?: continue
            cursor.use { c ->
                val idx = columns.associateWith { c.getColumnIndexOrThrow(it) }
                fun str(k: String): String? = idx[k]?.let { if (c.isNull(it)) null else c.getString(it) }
                fun num(k: String): Long? = idx[k]?.let { if (c.isNull(it)) null else c.getLong(it) }
                while (c.moveToNext()) {
                    check()
                    val mediaId = num("_id") ?: continue
                    val bytes = num("_size") ?: 0L
                    val modifiedSec = num("date_modified") ?: 0L
                    val takenRaw = num("datetaken")?.takeIf { it > 0L }
                    val relative = str("relative_path")
                    val generationModified = if (Build.VERSION.SDK_INT >= 30) num("generation_modified") ?: 0L else 0L
                    val revision = if (Build.VERSION.SDK_INT >= 30) generationModified else modifiedSec
                    val name = str("_display_name") ?: ""
                    val width = (num("width") ?: 0L).toInt()
                    val height = (num("height") ?: 0L).toInt()
                    val durationMs = num("duration") ?: 0L
                    val assetId = "$volume:$mediaId"
                    items.add(
                        VideoItem(
                            id = assetId,
                            bytes = bytes,
                            name = name,
                            folder = relative ?: "",
                            durationMs = durationMs,
                            width = width,
                            height = height,
                            takenAt = takenRaw,
                            modifiedAt = modifiedSec * 1000L,
                            revision = revision,
                            camera = relative?.startsWith("DCIM/Camera", ignoreCase = true) == true,
                            infoComplete = takenRaw != null && width > 0 && height > 0 && durationMs > 0L
                        )
                    )
                    uriById[assetId] = ContentUris.withAppendedId(base, mediaId)
                }
            }
        }

        val candidates = VideoCore.sizeCandidates(items)
        val hashed = ArrayList<Pair<VideoItem, String>>()
        var errors = 0
        var done = 0
        for (item in candidates) {
            check()
            val uri = uriById[item.id]
            var hash: String? = null
            if (uri != null) {
                hash = try {
                    val before = metadata(resolver, uri)
                    if (before == null || before[0] != item.bytes || before[1] * 1000L != item.modifiedAt || (Build.VERSION.SDK_INT >= 30 && before[2] != item.revision)) {
                        null
                    } else {
                        val digest = resolver.openInputStream(uri)?.use { stream -> ExactCore.digest(stream, item.bytes, ::check) }
                        if (metadata(resolver, uri) == before) digest else null
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: SecurityException) {
                    check()
                    null
                } catch (e: Exception) {
                    null
                }
            }
            if (hash == null) errors++ else hashed.add(item to hash)
            done++
            if (done % 10 == 0 || done == candidates.size) progress(done, candidates.size)
        }
        check()
        val status = collectionStatus()
        if (CollectionChangePolicy.mustAbort(status)) error("동영상 저장 볼륨이 변경됨: 다시 분석하세요")
        return VideoResult(
            groups = VideoCore.groups(hashed),
            errors = errors,
            processed = done,
            scanned = items.size,
            listChanged = status == CollectionChangePolicy.Status.PARTIAL_CHANGE
        )
    }

    private fun metadata(resolver: ContentResolver, uri: Uri): List<Long>? {
        val cols = if (Build.VERSION.SDK_INT >= 30) arrayOf("_size", "date_modified", "generation_modified") else arrayOf("_size", "date_modified")
        return resolver.query(uri, cols, null, null, null)?.use { c -> if (c.moveToFirst()) cols.indices.map { c.getLong(it) } else null }
    }
}
