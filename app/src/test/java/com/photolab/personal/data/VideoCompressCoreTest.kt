package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VideoCompressCoreTest {

    private fun meta(
        width: Int,
        height: Int,
        durationMs: Long = 0L,
        rotation: Int = 0,
        bitrate: Int = 0
    ) = VideoMeta(width, height, durationMs, rotation, bitrate)

    @Test fun presetsMatchTheDeviceSettings() {
        val presets = VideoCompressPreset.values().toList()
        assertEquals(
            listOf("균형 · 1080p H.265", "최대 절약 · 720p H.265", "원본 해상도 · H.265"),
            presets.map { it.label }
        )
        assertEquals(listOf("balanced1080", "small720", "archive"), presets.map { it.fileKey })

        // BALANCED_1080P: max edge 1080, target bitrate 4~6 Mbps.
        assertEquals(1080, VideoCompressPreset.BALANCED_1080P.maxEdge)
        assertTrue(VideoCompressPreset.BALANCED_1080P.bitrateTarget in 4_000_000..6_000_000)
        // SMALL_720P: max edge 720, target bitrate 2~3 Mbps.
        assertEquals(720, VideoCompressPreset.SMALL_720P.maxEdge)
        assertTrue(VideoCompressPreset.SMALL_720P.bitrateTarget in 2_000_000..3_000_000)
        // ARCHIVE_HEVC: no resolution cap (source resolution kept).
        assertEquals(null, VideoCompressPreset.ARCHIVE_HEVC.maxEdge)
        assertTrue(VideoCompressPreset.ARCHIVE_HEVC.bitrateTarget > 0)

        assertTrue(VideoCompressPreset.BALANCED_1080P.recommended)
        assertFalse(VideoCompressPreset.SMALL_720P.recommended)
        assertFalse(VideoCompressPreset.ARCHIVE_HEVC.recommended)

        // Output is always a new MP4 under Movies/PhotoLabCompressed/, HEVC first with an H.264 fallback.
        assertEquals("Movies/PhotoLabCompressed/", COMPRESS_OUTPUT_RELATIVE_PATH)
        assertEquals("video/mp4", COMPRESS_OUTPUT_MIME_TYPE)
        assertEquals("video/hevc", VIDEO_MIME_HEVC)
        assertEquals("video/avc", VIDEO_MIME_H264)
        assertEquals("audio/mp4a-latm", VIDEO_MIME_AUDIO_AAC)
    }

    @Test fun outputFileNameKeepsBaseAndAddsPresetSuffix() {
        assertEquals(
            "VID_20260101_compressed_balanced1080.mp4",
            VideoCompressCore.outputFileName("VID_20260101.mp4", VideoCompressPreset.BALANCED_1080P)
        )
        assertEquals(
            "clip_compressed_small720.mp4",
            VideoCompressCore.outputFileName("clip", VideoCompressPreset.SMALL_720P)
        )
        assertEquals(
            "a.b.c_compressed_archive.mp4",
            VideoCompressCore.outputFileName("a.b.c.MOV", VideoCompressPreset.ARCHIVE_HEVC)
        )
        // Path separators and illegal file name characters become underscores; the extension is replaced.
        assertEquals(
            "my_vid_eo_compressed_balanced1080.mp4",
            VideoCompressCore.outputFileName("my/vid?eo.mp4", VideoCompressPreset.BALANCED_1080P)
        )
        assertEquals(
            "movie_compressed_archive.mp4",
            VideoCompressCore.outputFileName("movie.mkv", VideoCompressPreset.ARCHIVE_HEVC)
        )
        // Blank / dot-only names fall back to "video"; leading dots are stripped.
        assertEquals(
            "video_compressed_small720.mp4",
            VideoCompressCore.outputFileName("   ", VideoCompressPreset.SMALL_720P)
        )
        assertEquals(
            "hidden_compressed_balanced1080.mp4",
            VideoCompressCore.outputFileName(".hidden.mp4", VideoCompressPreset.BALANCED_1080P)
        )
        // Very long names are cut to the 80 character base so the output stays a sane file name.
        val longName = "x".repeat(120) + ".mp4"
        val out = VideoCompressCore.outputFileName(longName, VideoCompressPreset.ARCHIVE_HEVC)
        assertEquals("x".repeat(VideoCompressCore.MAX_NAME_BASE) + "_compressed_archive.mp4", out)
    }

    @Test fun savingsMathFormatsAndBenefitJudgment() {
        val mb = 1024.0 * 1024.0
        // 420.5 MB → 98.2 MB: -76.6% and 322.3 MB saved.
        val original = (420.5 * mb).toLong()
        val compressed = (98.2 * mb).toLong()
        val s = VideoCompressCore.savings(original, compressed)
        assertEquals(original - compressed, s.savedBytes)
        assertEquals(76.6, s.savedPercent, 0.05)
        assertEquals("-76.6%", VideoCompressCore.savedPercentLabel(s))
        assertEquals("322.3 MB", VideoCompressCore.savedBytesLabel(s))
        assertTrue(s.beneficial)

        // Small saving still counts when the compressed file is strictly smaller.
        val tiny = VideoCompressCore.savings(1_000_000L, 999_999L)
        assertTrue(tiny.beneficial)
        assertEquals(1L, tiny.savedBytes)

        // Same size or larger compressed file → NOT beneficial (original must not be trashed).
        val same = VideoCompressCore.savings(5_000L, 5_000L)
        assertFalse(same.beneficial)
        assertEquals(0L, same.savedBytes)
        assertEquals("절감 없음", VideoCompressCore.savedPercentLabel(same))
        assertEquals("0 B", VideoCompressCore.savedBytesLabel(same))

        val bigger = VideoCompressCore.savings(100_000L, 130_000L)
        assertFalse(bigger.beneficial)
        assertEquals(-30_000L, bigger.savedBytes)
        assertTrue(bigger.savedPercent < 0.0)
        assertEquals("절감 없음", VideoCompressCore.savedPercentLabel(bigger))
        assertEquals("0 B", VideoCompressCore.savedBytesLabel(bigger))

        // Zero / negative inputs are clamped and never beneficial.
        val zero = VideoCompressCore.savings(0L, 0L)
        assertFalse(zero.beneficial)
        assertEquals(0.0, zero.savedPercent, 0.0001)
        assertFalse(VideoCompressCore.savings(0L, 100L).beneficial)
        assertFalse(VideoCompressCore.savings(-5L, 1L).beneficial)
        assertEquals(0L, VideoCompressCore.savings(-5L, 10L).originalBytes)
    }

    @Test fun rotationSwapsDisplayOrientation() {
        assertTrue(VideoCompressCore.isRotatedQuarterTurn(90))
        assertTrue(VideoCompressCore.isRotatedQuarterTurn(270))
        assertTrue(VideoCompressCore.isRotatedQuarterTurn(-90))
        assertTrue(VideoCompressCore.isRotatedQuarterTurn(450))
        assertFalse(VideoCompressCore.isRotatedQuarterTurn(0))
        assertFalse(VideoCompressCore.isRotatedQuarterTurn(180))
        assertFalse(VideoCompressCore.isRotatedQuarterTurn(360))

        val landscape = meta(1920, 1080)
        val portrait = meta(1920, 1080, rotation = 90)
        assertEquals(1920, VideoCompressCore.displayWidth(landscape))
        assertEquals(1080, VideoCompressCore.displayHeight(landscape))
        assertEquals(1080, VideoCompressCore.displayWidth(portrait))
        assertEquals(1920, VideoCompressCore.displayHeight(portrait))
        // Same long edge (1920) → same scale factor, but the target frame is portrait.
        assertEquals(0.5625f, VideoCompressCore.scaleFactor(portrait, VideoCompressPreset.BALANCED_1080P), 0.0001f)
        assertEquals(VideoSize(608, 1080), VideoCompressCore.targetSize(portrait, VideoCompressPreset.BALANCED_1080P))
        assertEquals(VideoSize(1080, 608), VideoCompressCore.targetSize(landscape, VideoCompressPreset.BALANCED_1080P))
    }

    @Test fun scaleFactorCapsLongEdgeAndNeverUpscales() {
        val uhd = meta(3840, 2160)
        assertEquals(1080f / 3840f, VideoCompressCore.scaleFactor(uhd, VideoCompressPreset.BALANCED_1080P), 0.0001f)
        assertEquals(720f / 3840f, VideoCompressCore.scaleFactor(uhd, VideoCompressPreset.SMALL_720P), 0.0001f)
        assertEquals(1f, VideoCompressCore.scaleFactor(uhd, VideoCompressPreset.ARCHIVE_HEVC), 0.0001f)

        // 1920x1080 is bigger than the 1080 long-edge cap → scaled down; 960x540 is already smaller → untouched.
        assertEquals(1080f / 1920f, VideoCompressCore.scaleFactor(meta(1920, 1080), VideoCompressPreset.BALANCED_1080P), 0.0001f)
        assertEquals(1f, VideoCompressCore.scaleFactor(meta(960, 540), VideoCompressPreset.BALANCED_1080P), 0.0001f)
        assertEquals(1f, VideoCompressCore.scaleFactor(meta(720, 404), VideoCompressPreset.SMALL_720P), 0.0001f)
        assertEquals(0.75f, VideoCompressCore.scaleFactor(meta(960, 540), VideoCompressPreset.SMALL_720P), 0.0001f)
        // Sources at or below the cap are never upscaled, whatever the preset.
        assertEquals(1f, VideoCompressCore.scaleFactor(meta(1920, 1080), VideoCompressPreset.ARCHIVE_HEVC), 0.0001f)
        // Invalid dimensions never divide by zero.
        assertEquals(1f, VideoCompressCore.scaleFactor(meta(0, 0), VideoCompressPreset.BALANCED_1080P), 0.0001f)
    }

    @Test fun targetSizeRoundsToEvenAndNeverUpscales() {
        val uhd = meta(3840, 2160)
        // 2160 x 1080/3840 = 607.5 → 608 (even); 2160 x 720/3840 = 405 → 404 (even).
        assertEquals(VideoSize(1080, 608), VideoCompressCore.targetSize(uhd, VideoCompressPreset.BALANCED_1080P))
        assertEquals(VideoSize(720, 404), VideoCompressCore.targetSize(uhd, VideoCompressPreset.SMALL_720P))
        assertEquals(VideoSize(3840, 2160), VideoCompressCore.targetSize(uhd, VideoCompressPreset.ARCHIVE_HEVC))

        // 1080p source under the 1080 long-edge cap → 1080x608; 720p source is not upscaled by ARCHIVE.
        assertEquals(VideoSize(1080, 608), VideoCompressCore.targetSize(meta(1920, 1080), VideoCompressPreset.BALANCED_1080P))
        assertEquals(VideoSize(720, 404), VideoCompressCore.targetSize(meta(1920, 1080), VideoCompressPreset.SMALL_720P))
        assertEquals(VideoSize(1280, 720), VideoCompressCore.targetSize(meta(1280, 720), VideoCompressPreset.ARCHIVE_HEVC))

        // Already small enough → kept as is (no upscaling).
        assertEquals(VideoSize(960, 540), VideoCompressCore.targetSize(meta(960, 540), VideoCompressPreset.BALANCED_1080P))
        assertEquals(VideoSize(640, 480), VideoCompressCore.targetSize(meta(640, 480), VideoCompressPreset.SMALL_720P))

        // Odd scaled height is rounded down to an even value; odd cap edge also becomes even.
        assertEquals(VideoSize(1080, 998), VideoCompressCore.targetSize(meta(1081, 1000), VideoCompressPreset.BALANCED_1080P))
        // Portrait UHD keeps its orientation.
        assertEquals(VideoSize(608, 1080), VideoCompressCore.targetSize(meta(2160, 3840), VideoCompressPreset.BALANCED_1080P))
        // Missing dimensions produce an empty size instead of a crash.
        assertEquals(VideoSize(0, 0), VideoCompressCore.targetSize(meta(0, 0), VideoCompressPreset.BALANCED_1080P))
        assertEquals(VideoSize(0, 0), VideoCompressCore.targetSize(meta(1920, 0), VideoCompressPreset.SMALL_720P))
    }

    @Test fun durationLabelFormatsMinutesAndHours() {
        assertEquals("-", VideoCompressCore.durationLabel(0L))
        assertEquals("-", VideoCompressCore.durationLabel(-10L))
        assertEquals("0:00", VideoCompressCore.durationLabel(999L))
        assertEquals("0:42", VideoCompressCore.durationLabel(42_000L))
        assertEquals("3:07", VideoCompressCore.durationLabel(187_000L))
        assertEquals("59:59", VideoCompressCore.durationLabel(3_599_000L))
        assertEquals("1:02:03", VideoCompressCore.durationLabel(3_723_000L))
    }
}
