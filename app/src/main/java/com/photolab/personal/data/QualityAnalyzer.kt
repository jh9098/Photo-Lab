package com.photolab.personal.data

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Analyses photos (MediaStore images) into a small grayscale grid using the system thumbnail
// (ContentResolver.loadThumbnail, API 29+) and scores sharpness/brightness. Read-only, no ML model.
class QualityAnalyzer(private val context: Context) {

    data class Candidate(
        val id: String,
        val name: String,
        val relativePath: String,
        val bytes: Long,
        val takenAt: Long,
        val modifiedAt: Long
    )

    suspend fun analyze(
        checkScope: () -> Boolean,
        onProgress: suspend (Int, Int) -> Unit = { _, _ -> }
    ): List<QualityItem> = withContext(Dispatchers.IO) {
        val candidates = queryImages()
        val out = ArrayList<QualityItem>(candidates.size)
        val job = currentCoroutineContext()[Job]
        var done = 0
        onProgress(0, candidates.size)
        for (c in candidates) {
            job?.ensureActive()
            if (!checkScope()) throw SecurityException("사진 접근 범위 변경")
            val scored = try {
                score(c.id)
            } catch (e: Exception) {
                null
            }
            if (scored != null) {
                out.add(
                    QualityItem(
                        id = c.id,
                        name = c.name,
                        relativePath = c.relativePath,
                        bytes = c.bytes,
                        takenAt = c.takenAt,
                        modifiedAt = c.modifiedAt,
                        sharpness = scored.first,
                        brightness = scored.second
                    )
                )
            }
            done++
            if (done % 20 == 0 || done == candidates.size) onProgress(done, candidates.size)
        }
        out
    }

    private fun score(id: String): Pair<Double, Double>? {
        val uri = imageUri(id) ?: return null
        val bmp = context.contentResolver.loadThumbnail(uri, Size(THUMB, THUMB), null)
        val w = bmp.width
        val h = bmp.height
        if (w <= 0 || h <= 0) return null
        val pixels = IntArray(w * h)
        bmp.getPixels(pixels, 0, w, 0, 0, w, h)
        bmp.recycle()
        val gray = QualityCore.toGray(pixels, w, h, QualityCore.GRID)
        return QualityCore.sharpness(gray) to QualityCore.brightness(gray)
    }

    private fun imageUri(id: String): Uri? {
        val volume = id.substringBeforeLast(':', "")
        val mediaId = id.substringAfterLast(':', "").toLongOrNull() ?: return null
        if (volume.isEmpty() || mediaId <= 0L) return null
        return runCatching { ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), mediaId) }.getOrNull()
    }

    private fun queryImages(): List<Candidate> {
        val out = ArrayList<Candidate>()
        val volumes = runCatching { MediaStore.getExternalVolumeNames(context).sorted() }.getOrDefault(emptyList())
        val columns = arrayOf("_id", "_display_name", "relative_path", "_size", "datetaken", "date_modified")
        val selection = if (Build.VERSION.SDK_INT >= 30) "is_pending=0 AND is_trashed=0" else "is_pending=0"
        for (volume in volumes) {
            val collection = MediaStore.Images.Media.getContentUri(volume)
            val cursor = runCatching { context.contentResolver.query(collection, columns, selection, null, "_id ASC") }.getOrNull() ?: continue
            cursor.use { c ->
                val idIdx = c.getColumnIndexOrThrow("_id")
                val nameIdx = c.getColumnIndexOrThrow("_display_name")
                val pathIdx = c.getColumnIndexOrThrow("relative_path")
                val sizeIdx = c.getColumnIndexOrThrow("_size")
                val takenIdx = c.getColumnIndexOrThrow("datetaken")
                val modIdx = c.getColumnIndexOrThrow("date_modified")
                while (c.moveToNext()) {
                    val id = c.getLong(idIdx)
                    if (id <= 0L) continue
                    val modified = if (c.isNull(modIdx)) 0L else c.getLong(modIdx) * 1000L
                    val takenRaw = if (c.isNull(takenIdx)) 0L else c.getLong(takenIdx)
                    out.add(
                        Candidate(
                            id = "$volume:$id",
                            name = if (c.isNull(nameIdx)) "" else c.getString(nameIdx) ?: "",
                            relativePath = if (c.isNull(pathIdx)) "" else c.getString(pathIdx) ?: "",
                            bytes = if (c.isNull(sizeIdx)) 0L else c.getLong(sizeIdx),
                            takenAt = if (takenRaw > 0L) takenRaw else modified,
                            modifiedAt = modified.takeIf { it > 0L } ?: takenRaw
                        )
                    )
                }
            }
        }
        return out
    }

    companion object {
        private const val THUMB = 96
    }
}
