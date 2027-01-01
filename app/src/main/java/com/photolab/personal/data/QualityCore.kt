package com.photolab.personal.data

// One analysed photo with its sharpness (laplacian variance) and brightness (mean luma, 0..255).
// `id` is "volume:mediaId"; `key` is the tool-scoped selection key.
data class QualityItem(
    val id: String,
    val name: String,
    val relativePath: String,
    val bytes: Long,
    val takenAt: Long,
    val modifiedAt: Long,
    val sharpness: Double,
    val brightness: Double
) {
    val key: String get() = "i:$id"
    val blurry: Boolean get() = QualityCore.isBlurry(sharpness)
    val dark: Boolean get() = QualityCore.isDark(brightness)
}

enum class QualityFilter(val label: String) {
    BLUR("흐림 의심"),
    DARK("어두움"),
    SCREENSHOT_30("스크린샷 30일+"),
    SCREENSHOT_90("스크린샷 90일+"),
    // DEV16: longer screenshot filters (same isOldScreenshot rule, 180 / 365 day boundaries).
    SCREENSHOT_180D("스크린샷 180일+"),
    SCREENSHOT_365D("스크린샷 365일+")
}

// Pure Kotlin "B-cut" heuristics on a small grayscale grid (64x64). These are NOT AI judgments:
// they only flag candidates by laplacian-variance sharpness and mean luma so the user reviews each one.
object QualityCore {
    const val GRID = 64
    const val BLUR_THRESHOLD = 25.0 // laplacian variance below this = blurry candidate
    const val DARK_THRESHOLD = 40.0 // mean luma (0..255) below this = dark candidate
    const val SCREENSHOT_30_DAYS = 30
    const val SCREENSHOT_90_DAYS = 90
    const val SCREENSHOT_180_DAYS = 180
    const val SCREENSHOT_365_DAYS = 365
    const val DAY_MS = 24L * 60L * 60L * 1000L
    const val DISCLAIMER = "AI가 아닌 선명도·밝기 기준 후보입니다. 꼭 확인 후 선택하세요"

    // Converts ARGB pixels (width x height) into a grid x grid grayscale array by box averaging.
    fun toGray(argb: IntArray, width: Int, height: Int, grid: Int = GRID): DoubleArray {
        require(width > 0 && height > 0 && argb.size >= width * height) { "invalid pixel buffer" }
        require(grid >= 4) { "grid must be >= 4" }
        val out = DoubleArray(grid * grid)
        val count = IntArray(grid * grid)
        for (y in 0 until height) {
            val gy = (y.toLong() * grid / height).toInt().coerceIn(0, grid - 1)
            for (x in 0 until width) {
                val p = argb[y * width + x]
                val r = (p shr 16) and 255
                val g = (p shr 8) and 255
                val b = p and 255
                val luma = 0.299 * r + 0.587 * g + 0.114 * b
                val gx = (x.toLong() * grid / width).toInt().coerceIn(0, grid - 1)
                val idx = gy * grid + gx
                out[idx] += luma
                count[idx]++
            }
        }
        for (i in out.indices) if (count[i] > 0) out[i] /= count[i].toDouble()
        return out
    }

    // Variance of the 4-neighbour Laplacian over interior pixels (higher = sharper edges).
    fun sharpness(gray: DoubleArray, size: Int = GRID): Double {
        require(gray.size >= size * size && size >= 3) { "invalid gray grid" }
        var sum = 0.0
        var sumSq = 0.0
        var n = 0
        for (y in 1 until size - 1) {
            for (x in 1 until size - 1) {
                val i = y * size + x
                val lap = 4.0 * gray[i] - gray[i - 1] - gray[i + 1] - gray[i - size] - gray[i + size]
                sum += lap
                sumSq += lap * lap
                n++
            }
        }
        if (n == 0) return 0.0
        val mean = sum / n
        return (sumSq / n - mean * mean).coerceAtLeast(0.0)
    }

    // Mean luma of the grid (0 = black, 255 = white).
    fun brightness(gray: DoubleArray, size: Int = GRID): Double {
        require(gray.size >= size * size) { "invalid gray grid" }
        var sum = 0.0
        val n = size * size
        for (i in 0 until n) sum += gray[i]
        return sum / n
    }

    fun isBlurry(sharpness: Double): Boolean = sharpness < BLUR_THRESHOLD
    fun isDark(brightness: Double): Boolean = brightness < DARK_THRESHOLD

    // Screenshot detection by folder name or file name ("Screenshots/", "Screenshot_20260101.png", "스크린샷").
    fun looksLikeScreenshot(relativePath: String, name: String): Boolean {
        val p = relativePath.lowercase()
        val n = name.lowercase()
        return p.contains("screenshot") || n.contains("screenshot") || p.contains("스크린샷") || n.contains("스크린샷")
    }

    fun ageDays(modifiedAt: Long, nowMs: Long): Long =
        if (modifiedAt <= 0L || nowMs <= modifiedAt) 0L else (nowMs - modifiedAt) / DAY_MS

    fun isOldScreenshot(item: QualityItem, nowMs: Long, days: Int = SCREENSHOT_30_DAYS): Boolean =
        looksLikeScreenshot(item.relativePath, item.name) && ageDays(item.modifiedAt, nowMs) >= days.toLong()

    fun matches(item: QualityItem, filter: QualityFilter, nowMs: Long): Boolean = when (filter) {
        QualityFilter.BLUR -> item.blurry
        QualityFilter.DARK -> item.dark
        QualityFilter.SCREENSHOT_30 -> isOldScreenshot(item, nowMs, SCREENSHOT_30_DAYS)
        QualityFilter.SCREENSHOT_90 -> isOldScreenshot(item, nowMs, SCREENSHOT_90_DAYS)
        QualityFilter.SCREENSHOT_180D -> isOldScreenshot(item, nowMs, SCREENSHOT_180_DAYS)
        QualityFilter.SCREENSHOT_365D -> isOldScreenshot(item, nowMs, SCREENSHOT_365_DAYS)
    }

    fun filter(items: List<QualityItem>, filter: QualityFilter, nowMs: Long): List<QualityItem> =
        items.filter { matches(it, filter, nowMs) }
}
