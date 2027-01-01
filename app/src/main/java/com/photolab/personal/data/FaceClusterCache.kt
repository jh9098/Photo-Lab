package com.photolab.personal.data

import android.content.Context
import java.io.File

// DEV17: JSON cache of face embeddings + person names inside the app's own files dir
// (no Room schema change, no external storage, no extra permission). Reopening the face screen shows
// the last result instantly, and a new scan reuses the embeddings of photos whose revision is unchanged.
// Only full-library scans write the cache; the file is written to a temp file and renamed atomically.
//
// SnapshotBackup (review export/import, format version 1) is unchanged: face embeddings and person
// names stay device-local and are NOT part of a review backup file.
object FaceClusterCache {
    const val FILE_NAME = "face_cluster_cache.json"
    private const val MAX_CACHE_BYTES = 48L * 1024L * 1024L

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): FaceCacheData? {
        val f = file(context)
        if (!f.exists() || f.length() <= 0L || f.length() > MAX_CACHE_BYTES) return null
        val raw = runCatching { f.readText(Charsets.UTF_8) }.getOrNull() ?: return null
        return FaceClusterCore.decodeCache(raw)
    }

    fun save(context: Context, data: FaceCacheData): Boolean {
        return runCatching {
            val text = FaceClusterCore.encodeCache(data)
            val bytes = text.toByteArray(Charsets.UTF_8)
            if (bytes.size > MAX_CACHE_BYTES) return false
            val target = file(context)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeBytes(bytes)
            if (!tmp.renameTo(target)) {
                tmp.copyTo(target, overwrite = true)
                tmp.delete()
            }
            true
        }.getOrDefault(false)
    }

    fun clear(context: Context) {
        runCatching { file(context).delete() }
        runCatching { File(context.filesDir, "$FILE_NAME.tmp").delete() }
    }
}
