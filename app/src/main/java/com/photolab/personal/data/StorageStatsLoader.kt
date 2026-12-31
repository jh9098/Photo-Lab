package com.photolab.personal.data

import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

// Read-only MediaStore query for the storage report: images (when photo access is granted) and videos
// only when the video permission is granted. No new permissions are requested here.
class StorageStatsLoader(private val context: Context) {

    suspend fun load(includeVideo: Boolean): List<StorageItem> = withContext(Dispatchers.IO) {
        val out = ArrayList<StorageItem>()
        val volumes = runCatching { MediaStore.getExternalVolumeNames(context).sorted() }.getOrDefault(emptyList())
        for (volume in volumes) {
            currentCoroutineContext().ensureActive()
            readCollection(MediaStore.Images.Media.getContentUri(volume), volume, video = false, out = out)
            if (includeVideo) readCollection(MediaStore.Video.Media.getContentUri(volume), volume, video = true, out = out)
        }
        out
    }

    private fun readCollection(collection: Uri, volume: String, video: Boolean, out: MutableList<StorageItem>) {
        val columns = arrayOf("_id", "_display_name", "relative_path", "_size", "datetaken", "date_modified", "mime_type")
        val selection = if (Build.VERSION.SDK_INT >= 30) "is_pending=0 AND is_trashed=0" else "is_pending=0"
        val cursor = runCatching {
            context.contentResolver.query(collection, columns, selection, null, "_size DESC")
        }.getOrNull() ?: return
        cursor.use { c ->
            val idIdx = c.getColumnIndexOrThrow("_id")
            val nameIdx = c.getColumnIndexOrThrow("_display_name")
            val pathIdx = c.getColumnIndexOrThrow("relative_path")
            val sizeIdx = c.getColumnIndexOrThrow("_size")
            val takenIdx = c.getColumnIndexOrThrow("datetaken")
            val modIdx = c.getColumnIndexOrThrow("date_modified")
            val mimeIdx = c.getColumnIndexOrThrow("mime_type")
            while (c.moveToNext()) {
                val id = c.getLong(idIdx)
                if (id <= 0L) continue
                val size = if (c.isNull(sizeIdx)) 0L else c.getLong(sizeIdx)
                if (size <= 0L) continue
                val takenRaw = if (c.isNull(takenIdx)) 0L else c.getLong(takenIdx)
                val modified = if (c.isNull(modIdx)) 0L else c.getLong(modIdx) * 1000L
                out.add(
                    StorageItem(
                        id = "$volume:$id",
                        name = if (c.isNull(nameIdx)) "" else c.getString(nameIdx) ?: "",
                        relativePath = if (c.isNull(pathIdx)) "" else c.getString(pathIdx) ?: "",
                        bytes = size,
                        takenAt = if (takenRaw > 0L) takenRaw else modified,
                        mimeType = if (c.isNull(mimeIdx)) "" else c.getString(mimeIdx) ?: "",
                        isVideo = video
                    )
                )
            }
        }
    }
}
