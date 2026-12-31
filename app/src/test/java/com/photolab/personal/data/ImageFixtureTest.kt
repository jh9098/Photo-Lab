package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.util.zip.Inflater
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

// Synthetic photo-like fixtures (see tools/make_fixtures.py) stored under src/test/resources/fixtures.
// Variants (JPEG re-encode, resize, rotation, crop, brightness) were produced offline and saved as PNG,
// then decoded here with a minimal 8-bit RGB PNG reader because Android unit tests have no java.awt.
// These are synthetic images, not real gallery photos, and Android ImageDecoder output is not exercised.
class ImageFixtureTest {
    private class RgbImage(val width: Int, val height: Int, val pixels: IntArray)

    private fun load(name: String): RgbImage {
        val stream = requireNotNull(javaClass.getResourceAsStream("/fixtures/$name")) { "missing fixture $name" }
        return decodePng(stream.use { it.readBytes() })
    }

    private fun decodePng(bytes: ByteArray): RgbImage {
        val input = DataInputStream(bytes.inputStream())
        val signature = ByteArray(8).also { input.readFully(it) }
        require(signature.contentEquals(byteArrayOf(0x89.toByte(), 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A))) { "not a PNG" }
        var width = 0
        var height = 0
        val idat = ByteArrayOutputStream()
        while (true) {
            val length = input.readInt()
            val type = ByteArray(4).also { input.readFully(it) }
            val data = ByteArray(length).also { input.readFully(it) }
            input.readInt() // CRC
            when (type.toString(Charsets.US_ASCII)) {
                "IHDR" -> {
                    width = be32(data, 0)
                    height = be32(data, 4)
                    require(data[8].toInt() == 8 && data[9].toInt() == 2 && data[12].toInt() == 0) { "expected 8-bit RGB non-interlaced PNG" }
                }
                "IDAT" -> idat.write(data)
                "IEND" -> break
            }
        }
        val stride = width * 3
        val raw = ByteArray(height * (stride + 1))
        val inflater = Inflater()
        try {
            inflater.setInput(idat.toByteArray())
            var offset = 0
            while (offset < raw.size) {
                val n = inflater.inflate(raw, offset, raw.size - offset)
                if (n == 0) {
                    if (inflater.finished()) break
                    error("inflate stalled")
                }
                offset += n
            }
            require(offset == raw.size) { "unexpected PNG payload size" }
        } finally {
            inflater.end()
        }
        val out = ByteArray(height * stride)
        for (y in 0 until height) {
            val filter = raw[y * (stride + 1)].toInt() and 255
            val src = y * (stride + 1) + 1
            val dst = y * stride
            for (x in 0 until stride) {
                val left = if (x >= 3) out[dst + x - 3].toInt() and 255 else 0
                val up = if (y > 0) out[dst - stride + x].toInt() and 255 else 0
                val upLeft = if (x >= 3 && y > 0) out[dst - stride + x - 3].toInt() and 255 else 0
                val value = raw[src + x].toInt() and 255
                val decoded = when (filter) {
                    0 -> value
                    1 -> value + left
                    2 -> value + up
                    3 -> value + ((left + up) / 2)
                    4 -> value + paeth(left, up, upLeft)
                    else -> error("unsupported PNG filter $filter")
                }
                out[dst + x] = (decoded and 255).toByte()
            }
        }
        val pixels = IntArray(width * height) { i ->
            val r = out[i * 3].toInt() and 255
            val g = out[i * 3 + 1].toInt() and 255
            val b = out[i * 3 + 2].toInt() and 255
            (r shl 16) or (g shl 8) or b
        }
        return RgbImage(width, height, pixels)
    }

    private fun be32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 255) shl 24) or ((data[offset + 1].toInt() and 255) shl 16) or
            ((data[offset + 2].toInt() and 255) shl 8) or (data[offset + 3].toInt() and 255)

    private fun paeth(a: Int, b: Int, c: Int): Int {
        val p = a + b - c
        val pa = abs(p - a)
        val pb = abs(p - b)
        val pc = abs(p - c)
        return if (pa <= pb && pa <= pc) a else if (pb <= pc) b else c
    }

    private fun downscale32(img: RgbImage): IntArray {
        val tw = 32
        val th = 32
        val out = IntArray(tw * th)
        fun channel(x: Int, y: Int, shift: Int): Int {
            val cx = x.coerceIn(0, img.width - 1)
            val cy = y.coerceIn(0, img.height - 1)
            return (img.pixels[cy * img.width + cx] shr shift) and 255
        }
        for (ty in 0 until th) {
            val sy = (ty + 0.5) * img.height / th - 0.5
            val y0 = floor(sy).toInt()
            val fy = sy - y0
            for (tx in 0 until tw) {
                val sx = (tx + 0.5) * img.width / tw - 0.5
                val x0 = floor(sx).toInt()
                val fx = sx - x0
                fun mix(shift: Int): Int {
                    val top = channel(x0, y0, shift) * (1 - fx) + channel(x0 + 1, y0, shift) * fx
                    val bottom = channel(x0, y0 + 1, shift) * (1 - fx) + channel(x0 + 1, y0 + 1, shift) * fx
                    return round(top * (1 - fy) + bottom * fy).toInt().coerceIn(0, 255)
                }
                out[ty * tw + tx] = (mix(16) shl 16) or (mix(8) shl 8) or mix(0)
            }
        }
        return out
    }

    private fun featureOf(img: RgbImage): VisualFeature =
        VisualCore.feature(downscale32(img), img.width.toDouble() / img.height)

    @Test fun fixtureDecoderReadsExpectedDimensions() {
        val base = load("scene1.png")
        assertEquals(192, base.width)
        assertEquals(144, base.height)
        assertEquals(192 * 144, base.pixels.size)
    }

    @Test fun jpegCompressionOfSameSceneIsVariantDuplicate() {
        val base = featureOf(load("scene1.png"))
        for (name in listOf("scene1_q85.png", "scene1_q50.png")) {
            val score = VisualCore.score(base, featureOf(load(name)))
            assertTrue("$name score=$score", score >= 0.97)
            assertEquals(name, "B", SimilarCore.classify(score, near = false))
        }
    }

    @Test fun downscaledCopyOfSameSceneIsVariantDuplicate() {
        val base = featureOf(load("scene1.png"))
        for (name in listOf("scene1_half.png", "scene1_quarter.png")) {
            val score = VisualCore.score(base, featureOf(load(name)))
            assertTrue("$name score=$score", score >= 0.97)
            assertEquals(name, "B", SimilarCore.classify(score, near = false))
        }
    }

    @Test fun differentScenesAreNotMatched() {
        val base = featureOf(load("scene1.png"))
        for (name in listOf("scene2.png", "scene3.png")) {
            val score = VisualCore.score(base, featureOf(load(name)))
            assertTrue("$name score=$score", score < 0.90)
            assertNull(name, SimilarCore.classify(score, near = false))
        }
    }

    // Documented limit: the current algorithm is not rotation-invariant; a quarter turn changes the
    // aspect ratio and is rejected by the ratio gate, so it is neither B nor C.
    @Test fun quarterTurnRotationIsNotMatched() {
        val score = VisualCore.score(featureOf(load("scene1.png")), featureOf(load("scene1_rot90.png")))
        assertEquals(0.0, score, 0.0)
        assertNull(SimilarCore.classify(score, near = true))
    }

    // Documented limit: a 5% border crop stays below the exact-variant threshold (0.97);
    // a 20% crop falls below the similar-photo threshold as well.
    @Test fun croppedCopiesStayBelowVariantThreshold() {
        val base = featureOf(load("scene1.png"))
        val score5 = VisualCore.score(base, featureOf(load("scene1_crop5.png")))
        assertTrue("crop5 score=$score5", score5 >= 0.5 && score5 < 0.97)
        val score20 = VisualCore.score(base, featureOf(load("scene1_crop20.png")))
        assertTrue("crop20 score=$score20", score20 < 0.90)
        assertNull(SimilarCore.classify(score20, near = false))
    }

    // Documented limit: exposure/brightness edits are outside the current feature's tolerance.
    @Test fun exposureShiftIsNotMatchedByCurrentVersion() {
        val score = VisualCore.score(featureOf(load("scene1.png")), featureOf(load("scene1_bright115.png")))
        assertTrue("bright115 score=$score", score < 0.97)
        assertNull(SimilarCore.classify(score, near = false))
    }
}
