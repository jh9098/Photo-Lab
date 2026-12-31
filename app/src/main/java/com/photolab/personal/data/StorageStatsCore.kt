package com.photolab.personal.data

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

// One photo/video row read from MediaStore for the storage report.
// `id` is "volume:mediaId"; `key` adds the media kind so image and video IDs can never collide.
data class StorageItem(
    val id: String,
    val name: String,
    val relativePath: String,
    val bytes: Long,
    val takenAt: Long,
    val mimeType: String = "",
    val isVideo: Boolean = false
) {
    val key: String get() = (if (isVideo) "v:" else "i:") + id
}

data class MonthlyStat(val month: String, val count: Int, val bytes: Long)

// Pure Kotlin storage report rules: largest files TOP N and per-month totals. No Android types.
object StorageStatsCore {
    const val TOP_LIMIT = 50

    // Largest files first (bytes desc, stable id tie-break), at most `limit` rows.
    fun buildTopLarge(items: List<StorageItem>, limit: Int = TOP_LIMIT): List<StorageItem> {
        if (limit <= 0) return emptyList()
        return items.filter { it.bytes > 0L }
            .sortedWith(compareByDescending<StorageItem> { it.bytes }.thenBy { it.id })
            .take(limit)
    }

    fun monthKey(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return String.format(Locale.US, "%04d-%02d", t.year, t.monthValue)
    }

    // Per YYYY-MM totals, most recent month first. Items without a positive date are skipped.
    fun buildMonthlyStats(items: List<StorageItem>, zone: ZoneId = ZoneId.systemDefault()): List<MonthlyStat> =
        items.filter { it.takenAt > 0L }
            .groupBy { monthKey(it.takenAt, zone) }
            .map { (month, rows) -> MonthlyStat(month, rows.size, rows.sumOf { it.bytes }) }
            .sortedByDescending { it.month }

    fun totalBytes(items: List<StorageItem>): Long = items.sumOf { it.bytes }

    fun maxMonthBytes(stats: List<MonthlyStat>): Long = stats.maxOfOrNull { it.bytes } ?: 0L

    // "2026-12" -> "2026.12" for the chart axis.
    fun monthLabel(month: String): String = month.replace('-', '.')

    // Bar fraction (0.0..1.0) of a month against the largest month; small non-zero months keep a visible sliver.
    fun barFraction(bytes: Long, maxBytes: Long): Float {
        if (bytes <= 0L || maxBytes <= 0L) return 0f
        val raw = (bytes.toDouble() / maxBytes.toDouble()).coerceIn(0.0, 1.0)
        return raw.toFloat().coerceAtLeast(0.03f)
    }
}
