package com.photolab.personal.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.util.Size
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.face.Face
import com.google.mlkit.vision.face.FaceDetection
import com.google.mlkit.vision.face.FaceDetector
import com.google.mlkit.vision.face.FaceDetectorOptions
import com.google.mlkit.vision.label.ImageLabel
import com.google.mlkit.vision.label.ImageLabeler
import com.google.mlkit.vision.label.ImageLabeling
import com.google.mlkit.vision.label.defaults.ImageLabelerOptions
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

// DEV14: on-device photo classification with the bundled (offline, non-Play-Services) ML Kit models:
// image labeling + face detection. Reads MediaStore images read-only and decodes at most a 320px
// thumbnail per photo. Nothing leaves the device — the app has no INTERNET / ACCESS_NETWORK_STATE permission.
class PhotoClassifier(private val context: Context) {

    private data class Candidate(
        val id: String,
        val name: String,
        val relativePath: String,
        val bytes: Long,
        val takenAt: Long,
        val modifiedAt: Long
    )

    // Sequential, low-memory pass over every image. A single photo failure is skipped (never aborts the run).
    // Cancellation keeps everything already collected by onPhoto (the caller owns that list) so the user can
    // stop a long run and still see what was classified so far.
    suspend fun analyze(
        checkScope: () -> Boolean,
        onProgress: suspend (done: Int, total: Int, counts: Map<PhotoCategory, Int>) -> Unit = { _, _, _ -> },
        onPhoto: (CategoryPhoto) -> Unit = {}
    ): List<CategoryPhoto> = withContext(Dispatchers.IO) {
        val candidates = queryImages()
        val labeler = ImageLabeling.getClient(
            ImageLabelerOptions.Builder()
                .setConfidenceThreshold(LABEL_THRESHOLD)
                .build()
        )
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_FAST)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_ALL)
                .setMinFaceSize(MIN_FACE_SIZE)
                .build()
        )
        val out = ArrayList<CategoryPhoto>(candidates.size)
        val counts = HashMap<PhotoCategory, Int>()
        var done = 0
        onProgress(0, candidates.size, emptyMap())
        try {
            for (c in candidates) {
                currentCoroutineContext().ensureActive()
                if (!checkScope()) throw SecurityException("사진 접근 범위 변경")
                val item = try {
                    classifyOne(c, labeler, detector)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    null
                }
                if (item != null) {
                    out.add(item)
                    onPhoto(item)
                    for (cat in item.categories) counts[cat] = (counts[cat] ?: 0) + 1
                }
                done++
                if (done % PROGRESS_STEP == 0 || done == candidates.size) {
                    onProgress(done, candidates.size, counts.toMap())
                }
            }
        } finally {
            runCatching { labeler.close() }
            runCatching { detector.close() }
        }
        out
    }

    private suspend fun classifyOne(c: Candidate, labeler: ImageLabeler, detector: FaceDetector): CategoryPhoto? {
        val uri = imageUri(c.id) ?: return null
        val bitmap: Bitmap = context.contentResolver.loadThumbnail(uri, Size(THUMB, THUMB), null)
        try {
            if (bitmap.width <= 0 || bitmap.height <= 0) return null
            val input = InputImage.fromBitmap(bitmap, 0)
            val imageLabels: List<ImageLabel> = try {
                labeler.process(input).awaitResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val faces: List<Face> = try {
                detector.process(input).awaitResult()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }
            val labels = imageLabels
                .map { PhotoLabel(it.text, it.confidence) }
                .sortedByDescending { it.confidence }
                .take(MAX_LABELS)
            val faceCount = faces.size
            val bothClosed = faceCount > 0 && faces.any { face ->
                val left = face.leftEyeOpenProbability
                val right = face.rightEyeOpenProbability
                left != null && right != null &&
                    left < PhotoCategoryRules.EYE_CLOSED_THRESHOLD &&
                    right < PhotoCategoryRules.EYE_CLOSED_THRESHOLD
            }
            val isScreenshot = PhotoCategoryRules.isScreenshot(c.name, c.relativePath)
            val categories = PhotoCategoryRules.classify(
                labels = labels.map { it.text to it.confidence },
                faceCount = faceCount,
                bothEyesClosed = bothClosed,
                isScreenshot = isScreenshot
            )
            return CategoryPhoto(
                id = c.id,
                name = c.name,
                relativePath = c.relativePath,
                bytes = c.bytes,
                takenAt = c.takenAt,
                modifiedAt = c.modifiedAt,
                categories = categories,
                labels = labels,
                faceCount = faceCount,
                bothEyesClosed = bothClosed
            )
        } finally {
            runCatching { bitmap.recycle() }
        }
    }

    // Wraps a Play Services Task without adding kotlinx-coroutines-play-services.
    private suspend fun <T> Task<T>.awaitResult(): T = suspendCancellableCoroutine { cont ->
        addOnSuccessListener { value -> if (cont.isActive) cont.resume(value) }
        addOnFailureListener { error -> if (cont.isActive) cont.resumeWithException(error) }
        addOnCanceledListener { if (cont.isActive) cont.cancel() }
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
        private const val THUMB = 320
        private const val PROGRESS_STEP = 10
        private const val MAX_LABELS = 6
        // Slightly below PhotoCategoryRules.MIN_LABEL_CONFIDENCE so borderline labels are kept for display
        // while the pure rules still decide which categories they support.
        private const val LABEL_THRESHOLD = 0.45f
        private const val MIN_FACE_SIZE = 0.1f
    }
}
