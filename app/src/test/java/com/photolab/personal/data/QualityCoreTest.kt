package com.photolab.personal.data

import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class QualityCoreTest {

    private val day = QualityCore.DAY_MS
    private val now = 200L * day

    private fun argb(w: Int, h: Int, luma: (Int, Int) -> Int): IntArray {
        val out = IntArray(w * h)
        for (y in 0 until h) for (x in 0 until w) {
            val v = luma(x, y).coerceIn(0, 255)
            out[y * w + x] = (0xFF shl 24) or (v shl 16) or (v shl 8) or v
        }
        return out
    }

    private fun qItem(
        id: String,
        name: String = "$id.jpg",
        path: String = "DCIM/Camera/",
        modifiedAt: Long = now - 5L * day,
        sharpness: Double = 100.0,
        brightness: Double = 100.0
    ) = QualityItem(id, name, path, 1000L, modifiedAt, modifiedAt, sharpness, brightness)

    @Test fun toGrayAveragesPixelsAndRejectsInvalidInput() {
        val white = QualityCore.toGray(argb(64, 64) { _, _ -> 255 }, 64, 64, 64)
        assertEquals(4096, white.size)
        assertEquals(255.0, white[0], 0.001)
        assertEquals(255.0, white.last(), 0.001)
        assertEquals(255.0, QualityCore.brightness(white), 0.001)

        // 128x128 downsampled to 64 grid: left half black, right half white -> cell 31 is 0, cell 32 is 255.
        val halves = QualityCore.toGray(argb(128, 128) { x, _ -> if (x < 64) 0 else 255 }, 128, 128, 64)
        assertEquals(0.0, halves[0], 0.001)
        assertEquals(0.0, halves[31], 0.001)
        assertEquals(255.0, halves[32], 0.001)
        assertEquals(255.0, halves[63], 0.001)
        assertEquals(127.5, QualityCore.brightness(halves), 0.001)

        assertThrows(IllegalArgumentException::class.java) { QualityCore.toGray(IntArray(10), 0, 10) }
        assertThrows(IllegalArgumentException::class.java) { QualityCore.toGray(IntArray(1), 10, 10) }
        assertThrows(IllegalArgumentException::class.java) { QualityCore.toGray(IntArray(64), 8, 8, grid = 2) }
    }

    @Test fun flatAndSmoothImagesAreBlurryWhileCheckerboardIsSharp() {
        // Flat gray image: zero laplacian variance -> blurry candidate.
        val flat = QualityCore.toGray(argb(64, 64) { _, _ -> 128 }, 64, 64, 64)
        assertEquals(0.0, QualityCore.sharpness(flat), 0.0001)
        assertTrue(QualityCore.isBlurry(QualityCore.sharpness(flat)))
        assertEquals(128.0, QualityCore.brightness(flat), 0.001)

        // Checkerboard: edges everywhere -> high laplacian variance, not blurry.
        val checker = QualityCore.toGray(argb(64, 64) { x, y -> if ((x + y) % 2 == 0) 255 else 0 }, 64, 64, 64)
        val checkerSharp = QualityCore.sharpness(checker)
        assertTrue("checker sharpness=$checkerSharp", checkerSharp > 1000.0)
        assertFalse(QualityCore.isBlurry(checkerSharp))
        assertEquals(127.5, QualityCore.brightness(checker), 0.001)

        // Low-amplitude smooth wave (like a defocused photo): variance well under the threshold -> blurry.
        val soft = QualityCore.toGray(
            argb(64, 64) { x, _ -> (128 + 4 * sin(2 * PI * x / 16.0)).roundToInt() },
            64, 64, 64
        )
        val softSharp = QualityCore.sharpness(soft)
        assertTrue("soft sharpness=$softSharp", softSharp > 0.0 && softSharp < QualityCore.BLUR_THRESHOLD)
        assertTrue(QualityCore.isBlurry(softSharp))
    }

    @Test fun brightnessSeparatesDarkFromBrightImages() {
        val dark = QualityCore.toGray(argb(64, 64) { _, _ -> 20 }, 64, 64, 64)
        assertTrue(QualityCore.isDark(QualityCore.brightness(dark)))

        val bright = QualityCore.toGray(argb(64, 64) { _, _ -> 200 }, 64, 64, 64)
        assertFalse(QualityCore.isDark(QualityCore.brightness(bright)))

        // Threshold boundary is strict: exactly at the threshold is not "dark".
        assertTrue(QualityCore.isDark(QualityCore.DARK_THRESHOLD - 0.1))
        assertFalse(QualityCore.isDark(QualityCore.DARK_THRESHOLD))
        assertTrue(QualityCore.isBlurry(QualityCore.BLUR_THRESHOLD - 0.1))
        assertFalse(QualityCore.isBlurry(QualityCore.BLUR_THRESHOLD))
    }

    @Test fun screenshotDetectionUsesFolderOrFileName() {
        assertTrue(QualityCore.looksLikeScreenshot("Pictures/Screenshots/", "Screenshot_20260101-101010.png"))
        assertTrue(QualityCore.looksLikeScreenshot("DCIM/Screenshots/", "whatever.png"))
        assertTrue(QualityCore.looksLikeScreenshot("Pictures/", "Screenshot_2026.jpg"))
        assertTrue(QualityCore.looksLikeScreenshot("Pictures/스크린샷/", "image.png"))
        assertTrue(QualityCore.looksLikeScreenshot("Download/", "screenshot.png"))
        assertFalse(QualityCore.looksLikeScreenshot("DCIM/Camera/", "IMG_20260101_101010.jpg"))
        assertFalse(QualityCore.looksLikeScreenshot("Pictures/KakaoTalk/", "photo_1.jpg"))
    }

    @Test fun oldScreenshotUses30And90DayThresholds() {
        val shot30 = qItem("a", name = "Screenshot_1.png", path = "Pictures/Screenshots/", modifiedAt = now - 30L * day)
        assertEquals(30L, QualityCore.ageDays(shot30.modifiedAt, now))
        assertTrue(QualityCore.isOldScreenshot(shot30, now, QualityCore.SCREENSHOT_30_DAYS))
        assertFalse(QualityCore.isOldScreenshot(shot30, now, QualityCore.SCREENSHOT_90_DAYS))

        val shot91 = shot30.copy(id = "b", modifiedAt = now - 91L * day)
        assertTrue(QualityCore.isOldScreenshot(shot91, now, QualityCore.SCREENSHOT_30_DAYS))
        assertTrue(QualityCore.isOldScreenshot(shot91, now, QualityCore.SCREENSHOT_90_DAYS))

        val recent = shot30.copy(id = "c", modifiedAt = now - 29L * day)
        assertFalse(QualityCore.isOldScreenshot(recent, now, QualityCore.SCREENSHOT_30_DAYS))
        assertFalse(QualityCore.isOldScreenshot(recent, now, QualityCore.SCREENSHOT_90_DAYS))

        // A normal camera photo is never an old screenshot, however old it is.
        val camera = qItem("d", name = "IMG_1.jpg", path = "DCIM/Camera/", modifiedAt = now - 400L * day)
        assertFalse(QualityCore.isOldScreenshot(camera, now, QualityCore.SCREENSHOT_30_DAYS))
        assertFalse(QualityCore.looksLikeScreenshot(camera.relativePath, camera.name))

        // Unknown/zero dates are never old; future dates clamp to 0 days.
        assertEquals(0L, QualityCore.ageDays(0L, now))
        assertEquals(0L, QualityCore.ageDays(now + 10L * day, now))
        assertFalse(QualityCore.isOldScreenshot(shot30.copy(id = "e", modifiedAt = 0L), now, QualityCore.SCREENSHOT_30_DAYS))
    }

    @Test fun screenshot180And365DayFiltersUseExactBoundaries() {
        // The class-level `now` is only 200 days after the epoch, so long-age screenshots need a later clock.
        val later = 600L * day
        // Boundary: exactly 180 days counts as 180일+, 179 days does not.
        val shot180 = qItem("s180", name = "Screenshot_180.png", path = "Pictures/Screenshots/", modifiedAt = later - 180L * day)
        val shot179 = shot180.copy(id = "s179", modifiedAt = later - 179L * day)
        val shot364 = shot180.copy(id = "s364", modifiedAt = later - 364L * day)
        val shot365 = shot180.copy(id = "s365", modifiedAt = later - 365L * day)
        val shot400 = shot180.copy(id = "s400", modifiedAt = later - 400L * day)
        val camera400 = qItem("cam400", name = "IMG_400.jpg", path = "DCIM/Camera/", modifiedAt = later - 400L * day)

        assertEquals(180L, QualityCore.ageDays(shot180.modifiedAt, later))
        assertTrue(QualityCore.matches(shot180, QualityFilter.SCREENSHOT_180D, later))
        assertFalse(QualityCore.matches(shot179, QualityFilter.SCREENSHOT_180D, later))
        assertFalse(QualityCore.matches(shot180, QualityFilter.SCREENSHOT_365D, later))
        assertTrue(QualityCore.matches(shot364, QualityFilter.SCREENSHOT_180D, later))
        assertFalse(QualityCore.matches(shot364, QualityFilter.SCREENSHOT_365D, later))
        assertTrue(QualityCore.matches(shot365, QualityFilter.SCREENSHOT_365D, later))
        assertTrue(QualityCore.matches(shot400, QualityFilter.SCREENSHOT_365D, later))
        assertFalse(QualityCore.matches(camera400, QualityFilter.SCREENSHOT_365D, later))
        // Unknown dates never match the long screenshot filters either.
        assertFalse(QualityCore.matches(shot400.copy(id = "nodate", modifiedAt = 0L), QualityFilter.SCREENSHOT_365D, later))

        // Filter lists and the chip order/labels: 30 → 90 → 180 → 365.
        val items = listOf(shot179, shot180, shot364, shot365, camera400)
        assertEquals(listOf("s180", "s364", "s365"), QualityCore.filter(items, QualityFilter.SCREENSHOT_180D, later).map { it.id })
        assertEquals(listOf("s365"), QualityCore.filter(items, QualityFilter.SCREENSHOT_365D, later).map { it.id })
        assertEquals(listOf("s179", "s180", "s364", "s365"), QualityCore.filter(items, QualityFilter.SCREENSHOT_90, later).map { it.id })
        assertEquals(
            listOf("흐림 의심", "어두움", "스크린샷 30일+", "스크린샷 90일+", "스크린샷 180일+", "스크린샷 365일+"),
            QualityFilter.values().map { it.label }
        )
        assertEquals(180, QualityCore.SCREENSHOT_180_DAYS)
        assertEquals(365, QualityCore.SCREENSHOT_365_DAYS)
    }

    @Test fun filterSelectsMatchingItemsAndCounts() {
        val items = listOf(
            qItem("blur", sharpness = 5.0, brightness = 120.0),
            qItem("dark", sharpness = 200.0, brightness = 10.0),
            qItem("blurDark", sharpness = 1.0, brightness = 2.0),
            qItem("shot30", name = "Screenshot_a.png", path = "Pictures/Screenshots/", modifiedAt = now - 40L * day),
            qItem("shot120", name = "Screenshot_b.png", path = "Pictures/Screenshots/", modifiedAt = now - 120L * day),
            qItem("clean", sharpness = 300.0, brightness = 150.0)
        )
        assertEquals(setOf("blur", "blurDark"), QualityCore.filter(items, QualityFilter.BLUR, now).map { it.id }.toSet())
        assertEquals(setOf("dark", "blurDark"), QualityCore.filter(items, QualityFilter.DARK, now).map { it.id }.toSet())
        assertEquals(setOf("shot30", "shot120"), QualityCore.filter(items, QualityFilter.SCREENSHOT_30, now).map { it.id }.toSet())
        assertEquals(setOf("shot120"), QualityCore.filter(items, QualityFilter.SCREENSHOT_90, now).map { it.id }.toSet())
        // The new 180/365 day filters never pick the 40/120 day screenshots or the clean camera photo.
        assertTrue(QualityCore.filter(items, QualityFilter.SCREENSHOT_180D, now).isEmpty())
        assertTrue(QualityCore.filter(items, QualityFilter.SCREENSHOT_365D, now).isEmpty())

        // Item flags follow the same thresholds.
        val blur = items[0]
        assertTrue(blur.blurry)
        assertFalse(blur.dark)
        assertEquals("i:blur", blur.key)
        assertTrue(QualityCore.DISCLAIMER.contains("꼭 확인"))
    }
}
