package com.photolab.personal.data

import java.util.Locale
import kotlin.math.roundToInt

// DEV16: pure Kotlin rules for offline video compression (Media3 Transformer).
// No Android or Media3 types here so the JVM unit tests cover the presets, sizing, output names and
// savings math. Nothing in this file writes or deletes anything: the compressor always creates a NEW
// file and the original video is only ever moved to the OS trash by the user's own explicit confirmation.

// One compression preset offered on the video compression screen.
// `maxEdge` is the longest edge of the output frame (null = keep the source resolution),
// `bitrateTarget` is the requested video bitrate in bits per second (audio is re-encoded to AAC 128 kbps).
enum class VideoCompressPreset(
    val label: String,
    val description: String,
    val maxEdge: Int?,
    val bitrateTarget: Int,
    val fileKey: String
) {
    BALANCED_1080P(
        label = "균형 · 1080p H.265",
        description = "추천 · 긴 변을 최대 1080으로 줄이고 H.265로 압축 (영상 약 5 Mbps)",
        maxEdge = 1080,
        bitrateTarget = 5_000_000,
        fileKey = "balanced1080"
    ),
    SMALL_720P(
        label = "최대 절약 · 720p H.265",
        description = "용량 우선 · 긴 변을 최대 720으로 줄이고 H.265로 압축 (영상 약 2.5 Mbps)",
        maxEdge = 720,
        bitrateTarget = 2_500_000,
        fileKey = "small720"
    ),
    ARCHIVE_HEVC(
        label = "원본 해상도 · H.265",
        description = "해상도는 그대로 두고 H.265 코덱 효율로만 절감 (영상 약 8 Mbps)",
        maxEdge = null,
        bitrateTarget = 8_000_000,
        fileKey = "archive"
    );

    val recommended: Boolean get() = this == BALANCED_1080P
}

// MIME strings Media3 Transformer uses (plain strings keep this file JVM-pure).
const val VIDEO_MIME_HEVC = "video/hevc"
const val VIDEO_MIME_H264 = "video/avc"
const val VIDEO_MIME_AUDIO_AAC = "audio/mp4a-latm"

// Output location: always a NEW file in the shared Movies collection (never overwrites the original).
const val COMPRESS_OUTPUT_RELATIVE_PATH = "Movies/PhotoLabCompressed/"
const val COMPRESS_OUTPUT_MIME_TYPE = "video/mp4"

// Source video facts read only to show info and pick a scale factor.
data class VideoMeta(
    val width: Int,
    val height: Int,
    val durationMs: Long = 0L,
    val rotationDegrees: Int = 0,
    val bitrate: Int = 0
)

data class VideoSize(val width: Int, val height: Int)

// UI phase of one compression run (kept here so MainActivity and the screen share one enum).
enum class CompressPhase { IDLE, RUNNING, DONE, FAILED, CANCELLED }

// Before/after comparison of a finished compression.
data class CompressSavings(val originalBytes: Long, val compressedBytes: Long) {
    val savedBytes: Long get() = originalBytes - compressedBytes
    val savedPercent: Double
        get() = if (originalBytes <= 0L) 0.0 else savedBytes.toDouble() * 100.0 / originalBytes.toDouble()

    // Safe-to-trash-original judgment: only a strictly smaller compressed file counts as a saving.
    val beneficial: Boolean get() = originalBytes > 0L && compressedBytes > 0L && savedBytes > 0L
}

object VideoCompressCore {
    const val MAX_NAME_BASE = 80
    const val SUFFIX_MARK = "_compressed_"

    private const val ILLEGAL_NAME_CHARS = "/\\:*?\"<>|"

    fun isRotatedQuarterTurn(rotationDegrees: Int): Boolean {
        val r = ((rotationDegrees % 360) + 360) % 360
        return r == 90 || r == 270
    }

    fun displayWidth(meta: VideoMeta): Int = if (isRotatedQuarterTurn(meta.rotationDegrees)) meta.height else meta.width

    fun displayHeight(meta: VideoMeta): Int = if (isRotatedQuarterTurn(meta.rotationDegrees)) meta.width else meta.height

    // Uniform scale factor passed to the scale effect: the long edge is capped at `preset.maxEdge`.
    // Sources already at or below the cap are never upscaled (1.0), and ARCHIVE keeps the full resolution.
    fun scaleFactor(meta: VideoMeta, preset: VideoCompressPreset): Float {
        val edge = preset.maxEdge ?: return 1f
        val longEdge = maxOf(displayWidth(meta), displayHeight(meta))
        if (longEdge <= 0 || longEdge <= edge) return 1f
        return edge.toFloat() / longEdge.toFloat()
    }

    // Expected display-oriented output size after capping the long edge. Even dimensions only (video
    // encoders need even width/height) and never upscaled; sources without a usable size return 0 x 0.
    fun targetSize(meta: VideoMeta, preset: VideoCompressPreset): VideoSize {
        val w = displayWidth(meta)
        val h = displayHeight(meta)
        if (w <= 0 || h <= 0) return VideoSize(0, 0)
        val edge = preset.maxEdge ?: return VideoSize(w, h)
        val longEdge = maxOf(w, h)
        if (longEdge <= edge) return VideoSize(w, h)
        val scale = edge.toDouble() / longEdge.toDouble()
        val shortEdge = minOf(w, h)
        val scaledShort = evenFloor((shortEdge * scale).roundToInt()).coerceAtLeast(2)
        val evenEdge = evenFloor(edge).coerceAtLeast(2)
        return if (w >= h) VideoSize(evenEdge, scaledShort) else VideoSize(scaledShort, evenEdge)
    }

    private fun evenFloor(value: Int): Int = (value / 2) * 2

    // "<원본명>_compressed_<preset>.mp4":
    // "VID_20260101.mp4" + BALANCED_1080P -> "VID_20260101_compressed_balanced1080.mp4".
    fun outputFileName(originalName: String, preset: VideoCompressPreset): String {
        val trimmed = originalName.trim()
        val dot = trimmed.lastIndexOf('.')
        val rawBase = if (dot > 0 && dot < trimmed.length - 1) trimmed.substring(0, dot) else trimmed
        val cleaned = rawBase
            .map { ch -> if (ch in ILLEGAL_NAME_CHARS || ch.code < 0x20) '_' else ch }
            .joinToString("")
            .trim()
            .trim('.')
            .take(MAX_NAME_BASE)
            .trim()
        val base = cleaned.ifBlank { "video" }
        return "${base}${SUFFIX_MARK}${preset.fileKey}.mp4"
    }

    fun savings(originalBytes: Long, compressedBytes: Long): CompressSavings =
        CompressSavings(originalBytes.coerceAtLeast(0L), compressedBytes.coerceAtLeast(0L))

    // "-76.6%" when the compressed file is smaller; "절감 없음" when it is the same size or larger.
    fun savedPercentLabel(savings: CompressSavings): String {
        if (!savings.beneficial) return "절감 없음"
        return String.format(Locale.US, "-%.1f%%", savings.savedPercent)
    }

    // "1,234 MB 절약" style byte difference label using the app's own formatter.
    fun savedBytesLabel(savings: CompressSavings): String =
        if (savings.beneficial) DisplayFormat.formatBytes(savings.savedBytes) else "0 B"

    // Coarse length label: "0:42", "3:07", "1:02:03"; "-" when the duration is unknown.
    fun durationLabel(durationMs: Long): String {
        if (durationMs <= 0L) return "-"
        val totalSec = durationMs / 1000L
        val h = totalSec / 3600L
        val m = (totalSec % 3600L) / 60L
        val s = totalSec % 60L
        return if (h > 0L) String.format(Locale.US, "%d:%02d:%02d", h, m, s)
        else String.format(Locale.US, "%d:%02d", m, s)
    }
}
