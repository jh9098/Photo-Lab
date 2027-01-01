package com.photolab.personal.data

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.PointF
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
import com.google.mlkit.vision.face.FaceLandmark
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.tensorflow.lite.Interpreter
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlin.math.abs
import kotlin.math.hypot

// DEV17: on-device face grouping pipeline (100% offline, no INTERNET permission).
//   1. ML Kit Face Detection (bundled model) finds faces + eye landmarks on a 1024px thumbnail.
//   2. Small/background faces and extreme side views are skipped (FaceClusterCore.isUsableFace).
//   3. The face is rotated/scaled onto the ArcFace 112 template (scaled to 128) by its two eyes and
//      rasterized to a 128x128 RGB crop, normalized to [-1, 1].
//   4. The bundled TFLite model intel0095_float32.tflite (Apache-2.0, see MODEL_LICENSE.md) produces a
//      256-dim embedding, which is L2-normalized and passed to FaceClusterCore.
//   5. Embeddings are cached per photo revision (FaceClusterCache) and reused on the next scan.
// Read-only: the pipeline never edits, moves or deletes any photo.
class FaceGrouper(private val context: Context) {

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
        threshold: Float = FaceThreshold.DEFAULT.value,
        onProgress: suspend (done: Int, total: Int, faces: Int) -> Unit = { _, _, _ -> },
        onPhoto: (FacePhotoFaces) -> Unit = {}
    ): FaceGroupResult = withContext(Dispatchers.IO) {
        val candidates = queryImages()
        val cached = FaceClusterCache.load(context)
        val cachedIndex = FaceClusterCore.cacheIndex(cached)
        val labels = HashMap(cached?.labels.orEmpty())
        val interpreter = openInterpreter()
        // Direct native-order buffers are the TFLite Java fast path (and keep the exact tensor byte size:
        // a flat float[] would be treated as shape [49152] and resize the [1,128,128,3] input tensor).
        val inputBuffer = ByteBuffer.allocateDirect(FACE_INPUT_SIZE * FACE_INPUT_SIZE * 3 * 4).order(ByteOrder.nativeOrder())
        val outputBuffer = ByteBuffer.allocateDirect(FACE_EMBEDDING_DIM * 4).order(ByteOrder.nativeOrder())
        val detector = FaceDetection.getClient(
            FaceDetectorOptions.Builder()
                .setPerformanceMode(FaceDetectorOptions.PERFORMANCE_MODE_ACCURATE)
                .setLandmarkMode(FaceDetectorOptions.LANDMARK_MODE_ALL)
                .setContourMode(FaceDetectorOptions.CONTOUR_MODE_NONE)
                .setClassificationMode(FaceDetectorOptions.CLASSIFICATION_MODE_NONE)
                .setMinFaceSize(MIN_FACE_SIZE)
                .build()
        )
        val out = ArrayList<FacePhotoFaces>(candidates.size)
        // Only successfully processed photos go to the cache, so a transient failure is retried next time.
        val cacheable = ArrayList<FacePhotoFaces>(candidates.size)
        var faces = 0
        var done = 0
        onProgress(0, candidates.size, 0)
        try {
            for (c in candidates) {
                currentCoroutineContext().ensureActive()
                if (!checkScope()) throw SecurityException("사진 접근 범위 변경")
                val revision = RevisionPolicy.fingerprint(c.modifiedAt, c.bytes)
                val hit = FaceClusterCore.reusablePhoto(cachedIndex, c.id, revision)
                val entry: FacePhotoFaces
                var cacheThis = true
                if (hit != null) {
                    entry = hit
                } else {
                    entry = try {
                        FacePhotoFaces(c.id, revision, embedPhoto(c, detector, interpreter, inputBuffer, outputBuffer))
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        cacheThis = false
                        FacePhotoFaces(c.id, revision, emptyList())
                    }
                }
                out.add(entry)
                if (cacheThis) cacheable.add(entry)
                onPhoto(entry)
                faces += entry.faces.size
                done++
                if (done % PROGRESS_STEP == 0 || done == candidates.size) onProgress(done, candidates.size, faces)
            }
        } finally {
            runCatching { detector.close() }
            runCatching { interpreter.close() }
        }
        val pruned = FaceClusterCore.pruneLabels(labels, cacheable)
        val cacheData = FaceCacheData(cacheable, pruned, System.currentTimeMillis())
        FaceClusterCache.save(context, cacheData)
        FaceGroupResult(
            photos = out,
            groups = FaceClusterCore.cluster(out, threshold),
            labels = pruned,
            totalFaces = faces,
            totalPhotos = candidates.size
        )
    }

    // Opens the bundled embedding model after checking its SHA-256. A mismatch aborts the scan instead
    // of running an unknown model.
    private fun openInterpreter(): Interpreter {
        val bytes = context.assets.open(FACE_MODEL_ASSET_PATH).use { it.readBytes() }
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        val hex = digest.joinToString("") { b -> (b.toInt() and 0xFF).toString(16).padStart(2, '0') }
        if (hex != FACE_MODEL_SHA256 || bytes.size != FACE_MODEL_BYTES) {
            throw IllegalStateException("얼굴 모델 파일 검증 실패")
        }
        val buffer = ByteBuffer.allocateDirect(bytes.size).order(ByteOrder.nativeOrder())
        buffer.put(bytes)
        buffer.rewind()
        return Interpreter(buffer, Interpreter.Options().setNumThreads(MODEL_THREADS))
    }

    private suspend fun embedPhoto(
        c: Candidate,
        detector: FaceDetector,
        interpreter: Interpreter,
        inputBuffer: ByteBuffer,
        outputBuffer: ByteBuffer
    ): List<FaceEmbedding> {
        val uri = imageUri(c.id) ?: return emptyList()
        val bitmap: Bitmap = context.contentResolver.loadThumbnail(uri, Size(THUMB, THUMB), null)
        try {
            val w = bitmap.width
            val h = bitmap.height
            if (w <= 0 || h <= 0) return emptyList()
            val faces: List<Face> = detector.process(InputImage.fromBitmap(bitmap, 0)).awaitResult()
            if (faces.isEmpty()) return emptyList()
            val out = ArrayList<FaceEmbedding>(faces.size)
            for (face in faces) {
                val box = face.boundingBox
                if (!FaceClusterCore.isUsableFace(box.width(), box.height(), w, h)) continue
                // Skip strong side views and tilted heads: the two-eye alignment cannot recover them.
                if (abs(face.headEulerAngleY) > MAX_YAW || abs(face.headEulerAngleZ) > MAX_ROLL) continue
                val eyeA = face.getLandmark(FaceLandmark.LEFT_EYE)?.position
                val eyeB = face.getLandmark(FaceLandmark.RIGHT_EYE)?.position
                if (eyeA == null || eyeB == null) continue
                // Order by image x so the crop is never mirrored, whatever landmark naming the detector uses.
                val (imageLeftEye, imageRightEye) = if (eyeA.x <= eyeB.x) eyeA to eyeB else eyeB to eyeA
                val input = alignFace(bitmap, imageLeftEye, imageRightEye) ?: continue
                val vector = runModel(interpreter, input, inputBuffer, outputBuffer) ?: continue
                out.add(
                    FaceEmbedding(
                        vector = vector,
                        left = (box.left.toFloat() / w).coerceIn(0f, 1f),
                        top = (box.top.toFloat() / h).coerceIn(0f, 1f),
                        right = (box.right.toFloat() / w).coerceIn(0f, 1f),
                        bottom = (box.bottom.toFloat() / h).coerceIn(0f, 1f)
                    )
                )
            }
            return out
        } finally {
            runCatching { bitmap.recycle() }
        }
    }

    // Similarity transform (translation + rotation + uniform scale) that maps both eye points onto the
    // 128x128 ArcFace template, then rasterizes that crop into the model's RGB [-1, 1] float input.
    private fun alignFace(source: Bitmap, leftEye: PointF, rightEye: PointF): FloatArray? {
        val eyeDistance = hypot(rightEye.x - leftEye.x, rightEye.y - leftEye.y)
        if (eyeDistance < 4f) return null
        val src = floatArrayOf(leftEye.x, leftEye.y, rightEye.x, rightEye.y)
        val dst = floatArrayOf(TEMPLATE_LEFT_EYE_X, TEMPLATE_LEFT_EYE_Y, TEMPLATE_RIGHT_EYE_X, TEMPLATE_RIGHT_EYE_Y)
        val matrix = Matrix()
        if (!matrix.setPolyToPoly(src, 0, dst, 0, 2)) return null
        val crop = Bitmap.createBitmap(FACE_INPUT_SIZE, FACE_INPUT_SIZE, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(crop)
            canvas.drawColor(Color.rgb(127, 127, 127))
            val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
            canvas.drawBitmap(source, matrix, paint)
            val pixels = IntArray(FACE_INPUT_SIZE * FACE_INPUT_SIZE)
            crop.getPixels(pixels, 0, FACE_INPUT_SIZE, 0, 0, FACE_INPUT_SIZE, FACE_INPUT_SIZE)
            val input = FloatArray(FACE_INPUT_SIZE * FACE_INPUT_SIZE * 3)
            var o = 0
            for (p in pixels) {
                input[o++] = ((p shr 16 and 0xFF) / 127.5f) - 1f
                input[o++] = ((p shr 8 and 0xFF) / 127.5f) - 1f
                input[o++] = ((p and 0xFF) / 127.5f) - 1f
            }
            return input
        } finally {
            runCatching { crop.recycle() }
        }
    }

    private fun runModel(interpreter: Interpreter, input: FloatArray, inputBuffer: ByteBuffer, outputBuffer: ByteBuffer): FloatArray? {
        if (input.size != FACE_INPUT_SIZE * FACE_INPUT_SIZE * 3) return null
        return try {
            inputBuffer.rewind()
            inputBuffer.asFloatBuffer().put(input)
            inputBuffer.rewind()
            outputBuffer.rewind()
            interpreter.run(inputBuffer, outputBuffer)
            outputBuffer.rewind()
            val raw = FloatArray(FACE_EMBEDDING_DIM)
            outputBuffer.asFloatBuffer().get(raw)
            val unit = FaceClusterCore.l2Normalize(raw)
            var norm2 = 0.0
            for (v in unit) norm2 += v.toDouble() * v.toDouble()
            if (norm2 < 1e-8) null else unit
        } catch (e: Exception) {
            null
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
        private const val THUMB = 1024
        private const val PROGRESS_STEP = 5
        private const val MIN_FACE_SIZE = 0.05f
        private const val MAX_YAW = 35f
        private const val MAX_ROLL = 45f
        private const val MODEL_THREADS = 2

        // ArcFace 112x112 5-point template (eyes only), scaled by 128/112 for the 128px model input.
        private const val TEMPLATE_SCALE = FACE_INPUT_SIZE / 112f
        private const val TEMPLATE_LEFT_EYE_X = 38.2946f * TEMPLATE_SCALE
        private const val TEMPLATE_LEFT_EYE_Y = 51.6963f * TEMPLATE_SCALE
        private const val TEMPLATE_RIGHT_EYE_X = 73.5318f * TEMPLATE_SCALE
        private const val TEMPLATE_RIGHT_EYE_Y = 51.5014f * TEMPLATE_SCALE

        // Used when a caller wants to persist a partial result after a cancelled scan.
        fun saveCache(context: Context, photos: List<FacePhotoFaces>, labels: Map<String, String>): Boolean {
            val pruned = FaceClusterCore.pruneLabels(labels, photos)
            return FaceClusterCache.save(context, FaceCacheData(photos, pruned, System.currentTimeMillis()))
        }
    }
}
