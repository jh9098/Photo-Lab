package com.photolab.personal.data
import android.content.Context
import androidx.room.*
import kotlinx.coroutines.flow.Flow

@Entity(tableName="media_asset", indices=[Index(value=["volume", "mediaId"], unique=true), Index(value=["bytes"])])
data class MediaAsset(@PrimaryKey val assetId: String, val volume: String, val mediaId: Long, val uri: String, val name: String, val mime: String?, val bytes: Long, val width: Int, val height: Int, val takenAt: Long?, val modifiedAt: Long, val revision: Long, val lastSeenRun: String, val addedAt: Long, val relativePath: String?, val bucketId: String?, val bucketName: String?, val generationAdded: Long?, val favorite: Boolean?, val readable: Boolean, val issue: String?)
@Entity(tableName="scan_cache")
data class ScanCache(@PrimaryKey val key: String, val fingerprint: String, val issue: String?)
@Dao interface MediaDao {
 @Query("SELECT * FROM media_asset WHERE readable=1 ORDER BY assetId") suspend fun visualCandidates(): List<MediaAsset>
 @Query("SELECT * FROM media_asset WHERE readable=1 AND bytes>0 AND bytes IN (SELECT bytes FROM media_asset WHERE readable=1 AND bytes>0 GROUP BY bytes HAVING COUNT(*)>1) ORDER BY bytes,assetId") suspend fun exactCandidates(): List<MediaAsset>
 @Query("SELECT * FROM media_asset WHERE assetId IN (:ids)") suspend fun byIds(ids: List<String>): List<MediaAsset>
 @Query("SELECT * FROM scan_cache WHERE `key` IN (:keys)") suspend fun cached(keys: List<String>): List<ScanCache>
 @Upsert suspend fun saveCache(items: List<ScanCache>)
 @Query("DELETE FROM scan_cache WHERE `key` NOT IN (SELECT assetId FROM media_asset)") suspend fun pruneCache()

 @Upsert suspend fun upsert(items: List<MediaAsset>)
 @Query("DELETE FROM media_asset WHERE lastSeenRun != :run") suspend fun removeUnseen(run: String)
 @Query("SELECT COUNT(*) FROM media_asset") fun count(): Flow<Int>
}
@Database(entities=[MediaAsset::class, ScanCache::class], version=2, exportSchema=true)
abstract class PhotoDatabase: RoomDatabase() {
 abstract fun mediaDao(): MediaDao
 companion object {
  @Volatile private var instance: PhotoDatabase? = null
  fun get(context: Context): PhotoDatabase = instance ?: synchronized(this) { instance ?: Room.databaseBuilder(context.applicationContext, PhotoDatabase::class.java, "photolab.db").addMigrations(object : androidx.room.migration.Migration(1,2) { override fun migrate(db: androidx.sqlite.db.SupportSQLiteDatabase) { db.execSQL("CREATE TABLE IF NOT EXISTS scan_cache (`key` TEXT NOT NULL PRIMARY KEY, fingerprint TEXT NOT NULL, issue TEXT)") } }).build().also { instance = it } }
 }
}
