package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.awt.Color
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import javax.imageio.IIOImage
import javax.imageio.ImageIO
import javax.imageio.ImageWriteParam
import kotlin.random.Random

// Synthetic photo-like fixtures (gradient background + shapes), decoded and re-encoded on the host JVM.
// These are synthetic images, not real gallery photos; Android ImageDecoder output is not exercised here.
class ImageFixtureTest {
    private fun scene(seed: Long, w: Int = 256, h: Int = 192): BufferedImage {
        val rng = Random(seed)
        val img = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = img.createGraphics()
        val top = IntArray(3) { rng.nextInt(256) }
        val bottom = IntArray(3) { rng.nextInt(256) }
        for (y in 0 until h) {
            val t = y.toDouble() / h
            g.color = Color(
                (top[0] * (1 - t) + bottom[0] * t).toInt(),
                (top[1] * (1 - t) + bottom[1] * t).toInt(),
                (top[2] * (1 - t) + bottom[2] * t).toInt()
            )
            g.drawLine(0, y, w, y)
        }
        repeat(12) {
            g.color = Color(rng.nextInt(256), rng.nextInt(256), rng.nextInt(256))
            val x = rng.nextInt(w)
            val y = rng.nextInt(h)
            val r = 8 + rng.nextInt(32)
            if (rng.nextBoolean()) g.fillOval(x - r, y - r, 2 * r, 2 * r)
            else g.fillRect(x - r, y - r, 2 * r, 2 * r)
        }
        g.dispose()
        return img
    }

    private fun jpeg(img: BufferedImage, quality: Float): BufferedImage {
        val writer = ImageIO.getImageWritersByFormatName("jpg").next()
        val param = writer.defaultWriteParam
        param.compressionMode = ImageWriteParam.MODE_EXPLICIT
        param.compressionQuality = quality
        val out = ByteArrayOutputStream()
        ImageIO.createImageOutputStream(out).use { stream ->
            writer.output = stream
            writer.write(null, IIOImage(img, null, null), param)
        }
        writer.dispose()
        return requireNotNull(ImageIO.read(ByteArrayInputStream(out.toByteArray())))
    }

    private fun resize(img: BufferedImage, w: Int, h: Int): BufferedImage {
        val out = BufferedImage(w, h, BufferedImage.TYPE_INT_RGB)
        val g = out.createGraphics()
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR)
        g.drawImage(img, 0, 0, w, h, null)
        g.dispose()
        return out
    }

    private fun featureOf(img: BufferedImage): VisualFeature {
        val small = resize(img, 32, 32)
        val rgb = IntArray(1024)
        small.getRGB(0, 0, 32, 32, rgb, 0, 32)
        return VisualCore.feature(rgb, img.width.toDouble() / img.height)
    }

    @Test fun jpegCompressionOfSameSceneIsVariantDuplicate() {
        val base = featureOf(scene(1))
        for (q in floatArrayOf(0.95f, 0.75f, 0.5f)) {
            val score = VisualCore.score(base, featureOf(jpeg(scene(1), q)))
            assertTrue("quality=$q score=$score", score >= 0.97)
            assertEquals("quality=$q", "B", SimilarCore.classify(score, near = false))
        }
    }

    @Test fun downscaledCopyOfSameSceneIsVariantDuplicate() {
        val orig = scene(1)
        val base = featureOf(orig)
        for (scale in doubleArrayOf(0.75, 0.5, 0.35)) {
            val small = jpeg(resize(orig, (256 * scale).toInt(), (192 * scale).toInt()), 0.85f)
            val score = VisualCore.score(base, featureOf(small))
            assertTrue("scale=$scale score=$score", score >= 0.97)
            assertEquals("scale=$scale", "B", SimilarCore.classify(score, near = false))
        }
    }

    @Test fun differentScenesAreNotMatched() {
        val base = featureOf(scene(1))
        for (seed in 2L..8L) {
            val score = VisualCore.score(base, featureOf(scene(seed)))
            assertTrue("seed=$seed score=$score", score < 0.90)
            assertNull("seed=$seed", SimilarCore.classify(score, near = false))
        }
    }

    // Documented limit: the current algorithm is not rotation-invariant; a quarter turn changes the
    // aspect ratio and is rejected by the ratio gate, so it is neither B nor C.
    @Test fun quarterTurnRotationIsNotMatched() {
        val orig = scene(1)
        val rotated = BufferedImage(orig.height, orig.width, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until orig.height) {
            for (x in 0 until orig.width) {
                rotated.setRGB(orig.height - 1 - y, x, orig.getRGB(x, y))
            }
        }
        val score = VisualCore.score(featureOf(orig), featureOf(rotated))
        assertEquals(0.0, score, 0.0)
        assertNull(SimilarCore.classify(score, near = true))
    }

    // Documented limit: small border crops stay below the exact-variant threshold (0.97); larger crops
    // fall below the similar-photo threshold as well.
    @Test fun croppedCopiesStayBelowVariantThreshold() {
        val orig = scene(1)
        val base = featureOf(orig)
        val crop5 = orig.getSubimage(12, 9, 256 - 24, 192 - 18)
        val score5 = VisualCore.score(base, featureOf(crop5))
        assertTrue("5% border crop score=$score5", score5 < 0.97)
        val crop20 = orig.getSubimage(51, 38, 256 - 102, 192 - 76)
        val score20 = VisualCore.score(base, featureOf(crop20))
        assertTrue("20% border crop score=$score20", score20 < 0.90)
        assertNull(SimilarCore.classify(score20, near = false))
    }

    // Documented limit: exposure/brightness edits are outside the current feature's tolerance.
    @Test fun exposureShiftIsNotMatchedByCurrentVersion() {
        val orig = scene(1)
        val brighter = BufferedImage(orig.width, orig.height, BufferedImage.TYPE_INT_RGB)
        for (y in 0 until orig.height) {
            for (x in 0 until orig.width) {
                val rgb = orig.getRGB(x, y)
                val r = (Math.min(255, ((rgb shr 16) and 255) * 115 / 100))
                val g = (Math.min(255, ((rgb shr 8) and 255) * 115 / 100))
                val b = (Math.min(255, (rgb and 255) * 115 / 100))
                brighter.setRGB(x, y, (r shl 16) or (g shl 8) or b)
            }
        }
        val score = VisualCore.score(featureOf(orig), featureOf(brighter))
        assertTrue("brightness +15% score=$score", score < 0.97)
        assertNull(SimilarCore.classify(score, near = false))
    }
}
