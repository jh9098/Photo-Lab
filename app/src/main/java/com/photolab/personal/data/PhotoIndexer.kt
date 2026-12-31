package com.photolab.personal.data

import android.content.ContentUris
import android.content.Context
import android.os.Build
import android.provider.MediaStore
import android.graphics.BitmapFactory
import kotlinx.coroutines.*
import androidx.room.withTransaction
import java.util.UUID

data class IndexProgress(val scanned: Int = 0, val valid: Int = 0, val errors: Int = 0, val complete: Boolean = false, val reused: Int = 0)
class PhotoIndexer(private val context: Context) {
 // Returns true when the MediaStore collection changed during the scan (warning only; rows were still saved).
 suspend fun scan(fullAccess: Boolean, checkScope: () -> Boolean, progress: suspend (IndexProgress) -> Unit): Boolean = withContext(Dispatchers.IO) {
  val db = PhotoDatabase.get(context)
  val resolver = context.contentResolver
  val run = UUID.randomUUID().toString()
  var scanned = 0; var valid = 0; var errors = 0
  val batch = ArrayList<MediaAsset>(500)
  val cacheBatch = ArrayList<ScanCache>(100)
  val staged = ArrayList<MediaAsset>()
  var reused = 0
  val volumes = MediaStore.getExternalVolumeNames(context).sorted()
  val versions = volumes.associateWith { if(Build.VERSION.SDK_INT >= 30) MediaStore.getVersion(context,it) else MediaStore.getVersion(context) }
  val generations = if(Build.VERSION.SDK_INT >= 30) volumes.associateWith { MediaStore.getGeneration(context,it) } else emptyMap()
  // Only a volume list change (SD card / volume attached or detached) aborts. A generation/version tick from other
  // apps' media activity is reported as a warning instead of discarding the index scan.
  fun collectionStatus(): CollectionChangePolicy.Status {
   val current = MediaStore.getExternalVolumeNames(context).sorted()
   if (current != volumes) return CollectionChangePolicy.Status.VOLUMES_CHANGED
   val currentVersions = volumes.associateWith { if(Build.VERSION.SDK_INT >= 30) MediaStore.getVersion(context,it) else MediaStore.getVersion(context) }
   val currentGenerations = if(Build.VERSION.SDK_INT >= 30) volumes.associateWith { MediaStore.getGeneration(context,it) } else emptyMap()
   return CollectionChangePolicy.evaluate(volumes, current, versions, currentVersions, generations, currentGenerations)
  }
  suspend fun flushCache() { if(cacheBatch.isNotEmpty()) { db.mediaDao().saveCache(cacheBatch.toList()); cacheBatch.clear() } }

  val columns = mutableListOf("_id", "_display_name", "mime_type", "_size", "width", "height", "datetaken", "date_added", "date_modified", "relative_path", "bucket_id", "bucket_display_name")
  if (Build.VERSION.SDK_INT >= 30) columns.addAll(listOf("generation_added", "generation_modified", "is_favorite"))
   for (volume in volumes) {
    val base = MediaStore.Images.Media.getContentUri(volume)
    val selection = if (Build.VERSION.SDK_INT >= 30) "is_pending=0 AND is_trashed=0" else "is_pending=0"
    val cursor = resolver.query(base, columns.toTypedArray(), selection, null, "_id ASC") ?: error("MediaStore 조회 실패: $volume")
    cursor.use { c ->
     val indices = columns.associateWith { c.getColumnIndexOrThrow(it) }
     fun str(k: String): String? = indices[k]?.let { if(c.isNull(it)) null else c.getString(it) }
     fun num(k: String): Long? = indices[k]?.let { if(c.isNull(it)) null else c.getLong(it) }
     var cached = emptyMap<String, ScanCache>()
     val canReuse = fullAccess && Build.VERSION.SDK_INT >= 30
     while(c.moveToNext()) {
      if(canReuse && c.position % 100 == 0) {
       val pos = c.position
       val keys = ArrayList<String>(100)
       do { keys.add("$volume:${num("_id")}") } while(keys.size < 100 && c.moveToNext())
       c.moveToPosition(pos)
       cached = db.mediaDao().cached(keys).associateBy { it.key }
      }
      currentCoroutineContext().ensureActive()
      if (!checkScope()) throw SecurityException("사진 접근 범위 변경")
      val id = num("_id") ?: error("사진 ID 누락")
      val uri = ContentUris.withAppendedId(base,id)
      val bytes = num("_size") ?: 0L
      val key = "$volume:$id"
      val fingerprint = RevisionPolicy.fingerprint(versions[volume], num("generation_added"), num("generation_modified"), num("date_added"), num("date_modified"), bytes, num("width"), num("height"), str("mime_type"), str("_display_name"))
      val old = cached[key]
      val issue = if(canReuse && RevisionPolicy.reusable(old?.fingerprint, fingerprint, old?.issue)) { reused++; null } else if(bytes <= 0) "EMPTY_OR_UNKNOWN_SIZE" else try {
       val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
       resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it,null,options) } ?: Unit
       if(options.outWidth <= 0 || options.outHeight <= 0) "UNSUPPORTED_OR_INVALID_HEADER" else null
      } catch(e: SecurityException) { "ACCESS_DENIED" } catch(e: java.io.IOException) { "READ_FAILED" }
      if(canReuse) cacheBatch.add(ScanCache(key,fingerprint,issue))
      if(cacheBatch.size >= 100) flushCache()
      scanned++; if(issue == null) valid++ else errors++
      batch.add(MediaAsset("$volume:$id",volume,id,uri.toString(),str("_display_name") ?: "",str("mime_type"),bytes,(num("width") ?: 0).toInt(),(num("height") ?: 0).toInt(),num("datetaken")?.takeIf { it > 0 },(num("date_modified") ?: 0)*1000,num("generation_modified") ?: (num("date_modified") ?: 0),run,(num("date_added") ?: 0)*1000,str("relative_path"),str("bucket_id"),str("bucket_display_name"),num("generation_added"),num("is_favorite")?.let { it != 0L },issue == null,issue))
      if(batch.size == 500) { staged.addAll(batch); batch.clear(); progress(IndexProgress(scanned,valid,errors,reused=reused)) }
     }
    }
   }
   flushCache()
   staged.addAll(batch)
   val status = collectionStatus()
   if(CollectionChangePolicy.mustAbort(status)) error("사진 저장 볼륨이 변경됨: 다시 분석하세요")
   db.withTransaction {
   if(MediaStore.getExternalVolumeNames(context).sorted() != volumes) error("사진 저장 볼륨이 변경됨: 다시 분석하세요")
   for(chunk in staged.chunked(500)) db.mediaDao().upsert(chunk)
   currentCoroutineContext().ensureActive()
   if(!checkScope()) throw SecurityException("사진 접근 범위 변경")
   db.mediaDao().removeUnseen(run)
   db.mediaDao().pruneCache()
  }
  progress(IndexProgress(scanned,valid,errors,true,reused))
  status == CollectionChangePolicy.Status.PARTIAL_CHANGE
 }
}
