package com.photolab.personal.data

import android.content.ContentResolver
import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore

// Resolves display metadata (file name, folder, resolution, size, taken date) for group member IDs.
// Primary source is the Room index; IDs missing from it (old snapshots without saved meta, or a fresh
// install) fall back to a direct MediaStore query per asset ID. Read-only, no new permissions.
class MetaLookup(private val context: Context) {

    suspend fun resolve(ids: Collection<String>): Map<String, AssetDisplayMeta> {
        if (ids.isEmpty()) return emptyMap()
        val wanted = ids.toSet()
        val result = HashMap<String, AssetDisplayMeta>()
        val dao = PhotoDatabase.get(context).mediaDao()
        wanted.chunked(400).forEach { chunk ->
            runCatching { dao.byIds(chunk) }.getOrNull()?.forEach { asset ->
                result[asset.assetId] = asset.toDisplayMeta()
            }
        }
        val missing = wanted.filter { it !in result }
        if (missing.isNotEmpty()) {
            val resolver = context.contentResolver
            for (id in missing) {
                val meta = runCatching { queryMediaStore(resolver, id) }.getOrNull() ?: continue
                result[id] = meta
            }
        }
        return result
    }

    private fun queryMediaStore(resolver: ContentResolver, assetId: String): AssetDisplayMeta? {
        val volume = assetId.substringBeforeLast(':', "")
        val mediaId = assetId.substringAfterLast(':', "").toLongOrNull() ?: return null
        if (volume.isEmpty() || mediaId <= 0L) return null
        // Photos are indexed first; video IDs (DEV12) fall back to the Video collection with duration.
        return queryCollection(resolver, MediaStore.Images.Media.getContentUri(volume), mediaId, video = false)
            ?: queryCollection(resolver, MediaStore.Video.Media.getContentUri(volume), mediaId, video = true)
    }

    private fun queryCollection(resolver: ContentResolver, collection: Uri, mediaId: Long, video: Boolean): AssetDisplayMeta? {
        val uri = ContentUris.withAppendedId(collection, mediaId)
        val columns = arrayOf("_display_name", "width", "height", "_size", "datetaken", "date_modified", "relative_path", "bucket_display_name", "duration")
        resolver.query(uri, columns, null, null, null)?.use { c ->
            if (!c.moveToFirst()) return null
            fun str(name: String): String {
                val index = c.getColumnIndex(name)
                return if (index >= 0 && !c.isNull(index)) c.getString(index) ?: "" else ""
            }
            fun long(name: String): Long {
                val index = c.getColumnIndex(name)
                return if (index >= 0 && !c.isNull(index)) c.getLong(index) else 0L
            }
            val taken = long("datetaken").takeIf { it > 0L } ?: long("date_modified").takeIf { it > 0L }?.times(1000L)
            val folder = str("relative_path").ifBlank { str("bucket_display_name") }
            return AssetDisplayMeta(
                name = str("_display_name"),
                folder = folder,
                width = long("width").toInt(),
                height = long("height").toInt(),
                bytes = long("_size"),
                takenAt = taken,
                durationMs = if (video) long("duration") else 0L
            )
        }
        return null
    }
}

fun MediaAsset.toDisplayMeta(): AssetDisplayMeta = AssetDisplayMeta(
    name = name,
    folder = relativePath?.takeIf { it.isNotBlank() } ?: bucketName.orEmpty(),
    width = width,
    height = height,
    bytes = bytes,
    takenAt = takenAt?.takeIf { it > 0L } ?: modifiedAt.takeIf { it > 0L }
)
