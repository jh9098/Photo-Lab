package com.photolab.personal.data

import java.util.Base64
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.sqrt

// DEV17: pure Kotlin core of the on-device "인물 묶기" (face grouping) feature.
// No Android, ML Kit or TFLite types live here, so the JVM unit tests cover normalization, cosine
// similarity, greedy centroid clustering, name (label) mapping, quantization and the cache codec.
//
// The embeddings come from the bundled Intel face-reidentification-retail-0095 TFLite model
// (256-dim, see MODEL_LICENSE.md). Scores are cosine similarities of L2-normalized vectors.
// Threshold calibration on public portraits is recorded in MODEL_LICENSE.md (default 0.58).

const val FACE_EMBEDDING_DIM = 256
const val FACE_INPUT_SIZE = 128

// Bundled embedding model (see MODEL_LICENSE.md): Intel face-reidentification-retail-0095, Apache-2.0,
// 4,500,984 bytes, RGB [-1, 1] at 128x128, 256-dim float32 output. Verified at load time and in CI.
const val FACE_MODEL_ASSET_PATH = "face/intel0095_float32.tflite"
const val FACE_MODEL_SHA256 = "0dd1addf3b165e61b1f1a1a957eeeaf1b9ce0c33472d48faa52b92a4fc9a83a0"
const val FACE_MODEL_BYTES = 4_500_984
const val FACE_CACHE_FORMAT = "photolab.face.cache"
const val FACE_CACHE_VERSION = 1
const val FACE_MIN_SIZE_FRACTION = 0.06f
const val FACE_MIN_SIZE_PX = 32

private const val MAX_CACHE_TEXT = 64 * 1024 * 1024
private const val MAX_CACHED_PHOTOS = 200_000
private const val MAX_FACES_PER_PHOTO = 64
private const val MAX_CACHED_LABELS = 400_000
private const val MAX_JSON_DEPTH = 16

// Adjustable grouping strictness. Lower threshold = merges more faces into one person.
enum class FaceThreshold(val value: Float, val label: String, val description: String) {
    LOOSE(0.45f, "넓게", "비슷한 얼굴을 더 적극적으로 묶습니다 · 다른 사람이 섞일 수 있음"),
    DEFAULT(0.58f, "기본", "권장 · 다른 사람은 섞지 않고 대부분의 같은 사람을 묶습니다"),
    STRICT(0.68f, "엄격", "확실히 같은 얼굴만 묶습니다 · 같은 사람이 여러 묶음으로 나뉠 수 있음");

    companion object {
        fun fromName(name: String?): FaceThreshold = values().firstOrNull { it.name == name } ?: DEFAULT
    }
}

// One face as stored for clustering: the L2-normalized embedding vector plus its bounding box
// normalized to 0..1 of the photo (used to crop the circular avatar from a MediaStore thumbnail).
class FaceEmbedding(
    val vector: FloatArray,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float
) {
    val boxWidth: Float get() = (right - left).coerceAtLeast(0f)
    val boxHeight: Float get() = (bottom - top).coerceAtLeast(0f)
    val boxArea: Float get() = boxWidth * boxHeight
}

// All faces detected in one photo. `revision` is RevisionPolicy.fingerprint(modifiedAt, bytes):
// when the photo file changes, the cached embeddings for that photo are not reused.
data class FacePhotoFaces(
    val photoId: String,
    val revision: String,
    val faces: List<FaceEmbedding>
)

// One face of one cluster. `key` ("photoId#faceIndex") is the stable handle a person name is stored under.
class FaceMember(
    val photoId: String,
    val faceIndex: Int,
    val embedding: FaceEmbedding
) {
    val key: String get() = FaceClusterCore.faceKey(photoId, faceIndex)
}

// A group of faces that belong to the same person (greedy centroid cluster).
class FaceCluster(
    val id: Int,
    val centroid: FloatArray,
    val members: List<FaceMember>
) {
    val photoIds: List<String> get() = members.map { it.photoId }.distinct()
    val faceCount: Int get() = members.size
    val photoCount: Int get() = photoIds.size

    // The largest face box is the clearest crop, so it becomes the circular avatar.
    val representative: FaceMember get() = members.maxByOrNull { it.embedding.boxArea } ?: members.first()
}

// Persistent cache payload (JSON, app-private file). Labels map "photoId#faceIndex" -> person name.
data class FaceCacheData(
    val photos: List<FacePhotoFaces>,
    val labels: Map<String, String> = emptyMap(),
    val savedAt: Long = 0L
)

// Result of one face scan run.
data class FaceGroupResult(
    val photos: List<FacePhotoFaces>,
    val groups: List<FaceCluster>,
    val labels: Map<String, String>,
    val totalFaces: Int,
    val totalPhotos: Int
)

object FaceClusterCore {

    fun faceKey(photoId: String, faceIndex: Int): String = "$photoId#$faceIndex"

    fun l2Normalize(vector: FloatArray): FloatArray {
        var sum = 0.0
        for (v in vector) sum += v.toDouble() * v.toDouble()
        val norm = sqrt(sum)
        if (norm < 1e-12) return FloatArray(vector.size)
        val out = FloatArray(vector.size)
        for (i in vector.indices) out[i] = (vector[i] / norm).toFloat()
        return out
    }

    // Cosine similarity of two vectors; 0 for empty, mismatched or degenerate input.
    fun cosine(a: FloatArray, b: FloatArray): Float {
        if (a.isEmpty() || a.size != b.size) return 0f
        var dot = 0.0
        var na = 0.0
        var nb = 0.0
        for (i in a.indices) {
            dot += a[i].toDouble() * b[i].toDouble()
            na += a[i].toDouble() * a[i].toDouble()
            nb += b[i].toDouble() * b[i].toDouble()
        }
        if (na <= 0.0 || nb <= 0.0) return 0f
        return (dot / sqrt(na * nb)).toFloat()
    }

    // Quality gate applied to ML Kit boxes before embedding: skip small background faces.
    fun isUsableFace(boxWidth: Int, boxHeight: Int, imageWidth: Int, imageHeight: Int): Boolean {
        if (boxWidth <= 0 || boxHeight <= 0 || imageWidth <= 0 || imageHeight <= 0) return false
        val shortSide = minOf(imageWidth, imageHeight)
        val minSide = max(FACE_MIN_SIZE_PX, (shortSide * FACE_MIN_SIZE_FRACTION).roundToInt())
        return minOf(boxWidth, boxHeight) >= minSide
    }

    // ---- Greedy centroid clustering ----

    private class ClusterAccum(
        val sum: DoubleArray,
        val members: MutableList<FaceMember>,
        var centroid: FloatArray
    )

    // Faces are visited in photo order; each face joins the most similar existing centroid when the
    // cosine similarity is at least `threshold`, otherwise it starts a new cluster. The centroid is
    // the L2-normalized mean of its members.
    fun cluster(photos: List<FacePhotoFaces>, threshold: Float): List<FaceCluster> {
        val accum = ArrayList<ClusterAccum>()
        for (photo in photos) {
            photo.faces.forEachIndexed { index, embedding ->
                if (embedding.vector.size != FACE_EMBEDDING_DIM) return@forEachIndexed
                val unit = l2Normalize(embedding.vector)
                var norm2 = 0.0
                for (v in unit) norm2 += v.toDouble() * v.toDouble()
                if (norm2 < 1e-8) return@forEachIndexed
                var best = -1
                var bestSim = Float.NEGATIVE_INFINITY
                for (k in accum.indices) {
                    var dot = 0.0
                    val c = accum[k].centroid
                    for (d in 0 until FACE_EMBEDDING_DIM) dot += unit[d].toDouble() * c[d].toDouble()
                    if (dot > bestSim) {
                        bestSim = dot.toFloat()
                        best = k
                    }
                }
                val member = FaceMember(photo.photoId, index, embedding)
                if (best >= 0 && bestSim >= threshold) {
                    val target = accum[best]
                    target.members.add(member)
                    for (d in 0 until FACE_EMBEDDING_DIM) target.sum[d] += unit[d].toDouble()
                    target.centroid = normalizeSum(target.sum)
                } else {
                    val sum = DoubleArray(FACE_EMBEDDING_DIM) { d -> unit[d].toDouble() }
                    accum.add(ClusterAccum(sum, mutableListOf(member), unit.copyOf()))
                }
            }
        }
        return accum.mapIndexed { i, a -> FaceCluster(i + 1, normalizeSum(a.sum), a.members.toList()) }
    }

    private fun normalizeSum(sum: DoubleArray): FloatArray {
        var norm = 0.0
        for (v in sum) norm += v * v
        norm = sqrt(norm)
        val out = FloatArray(sum.size)
        if (norm < 1e-12) return out
        for (i in sum.indices) out[i] = (sum[i] / norm).toFloat()
        return out
    }

    // ---- Person names (labels) ----

    fun unnamedLabel(ordinal: Int): String = "이름 없음 $ordinal"

    // Most frequent label among the cluster's faces (ties: first seen in member order).
    fun nameForCluster(cluster: FaceCluster, labels: Map<String, String>): String? {
        val counts = LinkedHashMap<String, Int>()
        for (member in cluster.members) {
            val name = labels[member.key]?.trim().orEmpty()
            if (name.isNotEmpty()) counts[name] = (counts[name] ?: 0) + 1
        }
        var bestName: String? = null
        var bestCount = 0
        for ((name, count) in counts) {
            if (count > bestCount) {
                bestName = name
                bestCount = count
            }
        }
        return bestName
    }

    // Cluster id -> display name: the saved person name, or "이름 없음 1", "이름 없음 2"...
    fun displayNames(clusters: List<FaceCluster>, labels: Map<String, String>): Map<Int, String> {
        val out = LinkedHashMap<Int, String>()
        var unnamed = 0
        for (cluster in clusters) {
            val named = nameForCluster(cluster, labels)
            if (named != null) {
                out[cluster.id] = named
            } else {
                unnamed++
                out[cluster.id] = unnamedLabel(unnamed)
            }
        }
        return out
    }

    // Names every face of the cluster (a blank name clears the label -> back to "이름 없음 N").
    // Because labels are stored per face key, the name survives re-clustering and follows the
    // person when new photos join the cluster.
    fun labelCluster(cluster: FaceCluster, name: String, labels: Map<String, String>): Map<String, String> {
        val clean = name.trim()
        val out = LinkedHashMap(labels)
        for (member in cluster.members) {
            if (clean.isEmpty()) out.remove(member.key) else out[member.key] = clean
        }
        return out
    }

    // Drops labels whose face no longer exists (photo deleted, trashed or changed).
    fun pruneLabels(labels: Map<String, String>, photos: List<FacePhotoFaces>): Map<String, String> {
        val valid = HashSet<String>()
        for (photo in photos) {
            for (i in photo.faces.indices) valid.add(faceKey(photo.photoId, i))
        }
        val out = LinkedHashMap<String, String>()
        for ((key, name) in labels) {
            if (key in valid && name.isNotBlank()) out[key] = name
        }
        return out
    }

    fun withoutPhotos(data: FaceCacheData, removed: Set<String>): FaceCacheData {
        val photos = data.photos.filter { it.photoId !in removed }
        return FaceCacheData(photos, pruneLabels(data.labels, photos), data.savedAt)
    }

    // Revision-based cache reuse: only a photo whose revision still matches reuses cached embeddings.
    fun reusablePhoto(index: Map<String, FacePhotoFaces>, photoId: String, revision: String): FacePhotoFaces? {
        val hit = index[photoId] ?: return null
        return if (hit.revision == revision) hit else null
    }

    fun cacheIndex(data: FaceCacheData?): Map<String, FacePhotoFaces> =
        data?.photos?.associateBy { it.photoId }.orEmpty()

    // ---- Compact embedding storage (int8 quantization of the L2-normalized vector) ----

    fun quantize(vector: FloatArray): ByteArray {
        val unit = l2Normalize(vector)
        val out = ByteArray(unit.size)
        for (i in unit.indices) {
            out[i] = (unit[i].coerceIn(-1f, 1f) * 127f).roundToInt().coerceIn(-127, 127).toByte()
        }
        return out
    }

    fun dequantize(bytes: ByteArray): FloatArray {
        val v = FloatArray(bytes.size) { bytes[it].toFloat() / 127f }
        return l2Normalize(v)
    }

    // ---- JSON cache codec (pure Kotlin, no org.json, so JVM tests cover it) ----

    fun encodeCache(data: FaceCacheData): String = buildString {
        append("{\"format\":").append(jsonQuote(FACE_CACHE_FORMAT))
        append(",\"version\":").append(FACE_CACHE_VERSION)
        append(",\"savedAt\":").append(data.savedAt)
        append(",\"photos\":[")
        data.photos.forEachIndexed { pi, photo ->
            if (pi > 0) append(',')
            append("{\"id\":").append(jsonQuote(photo.photoId))
            append(",\"rev\":").append(jsonQuote(photo.revision))
            append(",\"faces\":[")
            photo.faces.forEachIndexed { fi, face ->
                if (fi > 0) append(',')
                append("{\"box\":[").append(face.left).append(',').append(face.top)
                    .append(',').append(face.right).append(',').append(face.bottom).append(']')
                append(",\"vec\":").append(jsonQuote(Base64.getEncoder().encodeToString(quantize(face.vector))))
                append('}')
            }
            append("]}")
        }
        append("],\"labels\":{")
        var first = true
        for ((key, name) in data.labels) {
            if (name.isBlank()) continue
            if (!first) append(',')
            first = false
            append(jsonQuote(key)).append(':').append(jsonQuote(name))
        }
        append("}}")
    }

    fun decodeCache(raw: String?): FaceCacheData? {
        if (raw == null || raw.isBlank() || raw.length > MAX_CACHE_TEXT) return null
        return try {
            val root = FaceJsonReader(raw).parseDocument() as? Map<*, *> ?: return null
            if (root["format"] != FACE_CACHE_FORMAT) return null
            if ((root["version"] as? Number)?.toInt() != FACE_CACHE_VERSION) return null
            val savedAt = (root["savedAt"] as? Number)?.toLong() ?: 0L
            val photosRaw = root["photos"] as? List<*> ?: return null
            if (photosRaw.size > MAX_CACHED_PHOTOS) return null
            val photos = ArrayList<FacePhotoFaces>(photosRaw.size)
            val seen = HashSet<String>()
            for (item in photosRaw) {
                val o = item as? Map<*, *> ?: return null
                val id = o["id"] as? String ?: return null
                if (id.isEmpty() || !seen.add(id)) return null
                val rev = o["rev"] as? String ?: ""
                val facesRaw = o["faces"] as? List<*> ?: return null
                if (facesRaw.size > MAX_FACES_PER_PHOTO) return null
                val faces = ArrayList<FaceEmbedding>(facesRaw.size)
                for (f in facesRaw) {
                    val fo = f as? Map<*, *> ?: return null
                    val box = fo["box"] as? List<*> ?: return null
                    if (box.size != 4) return null
                    val left = (box[0] as? Number)?.toFloat() ?: return null
                    val top = (box[1] as? Number)?.toFloat() ?: return null
                    val right = (box[2] as? Number)?.toFloat() ?: return null
                    val bottom = (box[3] as? Number)?.toFloat() ?: return null
                    val vecText = fo["vec"] as? String ?: return null
                    val bytes = try {
                        Base64.getDecoder().decode(vecText)
                    } catch (e: IllegalArgumentException) {
                        return null
                    }
                    if (bytes.size != FACE_EMBEDDING_DIM) return null
                    faces.add(FaceEmbedding(dequantize(bytes), left, top, right, bottom))
                }
                photos.add(FacePhotoFaces(id, rev, faces))
            }
            val labels = LinkedHashMap<String, String>()
            val labelsRaw = root["labels"] as? Map<*, *>
            if (labelsRaw != null) {
                if (labelsRaw.size > MAX_CACHED_LABELS) return null
                for ((rawKey, rawName) in labelsRaw) {
                    val key = rawKey as? String ?: continue
                    val name = rawName as? String ?: continue
                    if (key.isNotEmpty() && name.isNotBlank()) labels[key] = name
                }
            }
            FaceCacheData(photos, labels, savedAt)
        } catch (e: Exception) {
            null
        }
    }

    private fun jsonQuote(value: String): String {
        val sb = StringBuilder(value.length + 2)
        sb.append('"')
        for (ch in value) {
            when (ch) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                '\b' -> sb.append("\\b")
                '\u000C' -> sb.append("\\f")
                else -> if (ch < ' ') sb.append("\\u").append(ch.code.toString(16).padStart(4, '0')) else sb.append(ch)
            }
        }
        sb.append('"')
        return sb.toString()
    }
}

private class FaceJsonError(message: String) : Exception(message)

// Minimal JSON reader for the cache file only (objects, arrays, strings, numbers, true/false/null).
private class FaceJsonReader(private val text: String) {
    private var pos = 0

    fun parseDocument(): Any? {
        skipWhitespace()
        val value = parseValue(0)
        skipWhitespace()
        if (pos != text.length) throw FaceJsonError("trailing content")
        return value
    }

    private fun skipWhitespace() {
        while (pos < text.length && text[pos].isWhitespace()) pos++
    }

    private fun parseValue(depth: Int): Any? {
        if (depth > MAX_JSON_DEPTH) throw FaceJsonError("too deep")
        if (pos >= text.length) throw FaceJsonError("unexpected end")
        return when (val c = text[pos]) {
            '{' -> parseObject(depth)
            '[' -> parseArray(depth)
            '"' -> parseString()
            't' -> {
                expect("true")
                true
            }
            'f' -> {
                expect("false")
                false
            }
            'n' -> {
                expect("null")
                null
            }
            else -> if (c == '-' || c.isDigit()) parseNumber() else throw FaceJsonError("unexpected char")
        }
    }

    private fun expect(word: String) {
        if (!text.startsWith(word, pos)) throw FaceJsonError("expected $word")
        pos += word.length
    }

    private fun parseObject(depth: Int): Map<String, Any?> {
        val out = LinkedHashMap<String, Any?>()
        pos++ // {
        skipWhitespace()
        if (pos < text.length && text[pos] == '}') {
            pos++
            return out
        }
        while (true) {
            skipWhitespace()
            if (pos >= text.length || text[pos] != '"') throw FaceJsonError("expected key")
            val key = parseString()
            skipWhitespace()
            if (pos >= text.length || text[pos] != ':') throw FaceJsonError("expected :")
            pos++
            skipWhitespace()
            out[key] = parseValue(depth + 1)
            skipWhitespace()
            if (pos >= text.length) throw FaceJsonError("unexpected end")
            when (text[pos]) {
                ',' -> pos++
                '}' -> {
                    pos++
                    return out
                }
                else -> throw FaceJsonError("expected , or }")
            }
        }
    }

    private fun parseArray(depth: Int): List<Any?> {
        val out = ArrayList<Any?>()
        pos++ // [
        skipWhitespace()
        if (pos < text.length && text[pos] == ']') {
            pos++
            return out
        }
        while (true) {
            skipWhitespace()
            out.add(parseValue(depth + 1))
            skipWhitespace()
            if (pos >= text.length) throw FaceJsonError("unexpected end")
            when (text[pos]) {
                ',' -> pos++
                ']' -> {
                    pos++
                    return out
                }
                else -> throw FaceJsonError("expected , or ]")
            }
        }
    }

    private fun parseString(): String {
        val sb = StringBuilder()
        pos++ // opening quote
        while (true) {
            if (pos >= text.length) throw FaceJsonError("unterminated string")
            val c = text[pos++]
            when (c) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (pos >= text.length) throw FaceJsonError("bad escape")
                    when (val e = text[pos++]) {
                        '"' -> sb.append('"')
                        '\\' -> sb.append('\\')
                        '/' -> sb.append('/')
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            if (pos + 4 > text.length) throw FaceJsonError("bad unicode escape")
                            val code = text.substring(pos, pos + 4).toIntOrNull(16) ?: throw FaceJsonError("bad unicode escape")
                            sb.append(code.toChar())
                            pos += 4
                        }
                        else -> throw FaceJsonError("bad escape $e")
                    }
                }
                else -> sb.append(c)
            }
        }
    }

    private fun parseNumber(): Any {
        val start = pos
        while (pos < text.length) {
            val c = text[pos]
            if (c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E' || c.isDigit()) pos++ else break
        }
        val raw = text.substring(start, pos)
        if (raw.any { it == '.' || it == 'e' || it == 'E' }) {
            return raw.toDoubleOrNull() ?: throw FaceJsonError("bad number")
        }
        return raw.toLongOrNull() ?: throw FaceJsonError("bad number")
    }
}
