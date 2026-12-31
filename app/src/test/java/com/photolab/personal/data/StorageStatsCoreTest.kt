package com.photolab.personal.data

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StorageStatsCoreTest {

    private val utc = ZoneId.of("UTC")

    private fun at(year: Int, month: Int, day: Int, hour: Int = 12): Long =
        ZonedDateTime.of(year, month, day, hour, 0, 0, 0, utc).toInstant().toEpochMilli()

    private fun item(
        id: String,
        bytes: Long,
        takenAt: Long,
        name: String = "$id.jpg",
        video: Boolean = false
    ) = StorageItem(id, name, "DCIM/Camera/", bytes, takenAt, if (video) "video/mp4" else "image/jpeg", video)

    @Test fun topLargeSortsBySizeDescAndCapsAtLimit() {
        val items = listOf(
            item("v:1", 500, at(2026, 1, 1)),
            item("v:2", 9000, at(2026, 1, 2)),
            item("v:3", 0, at(2026, 1, 3)),
            item("v:4", 3000, at(2026, 1, 4)),
            item("v:5", 9000, at(2026, 1, 5))
        )
        val top = StorageStatsCore.buildTopLarge(items, limit = 3)
        assertEquals(listOf("v:2", "v:5", "v:4"), top.map { it.id })
        // 0-byte rows never appear.
        assertEquals(4, StorageStatsCore.buildTopLarge(items, limit = 50).size)
        assertEquals(StorageStatsCore.TOP_LIMIT, StorageStatsCore.buildTopLarge((1..80).map { item("v:$it", it.toLong() * 10, at(2026, 1, 1)) }).size)
        assertTrue(StorageStatsCore.buildTopLarge(items, limit = 0).isEmpty())
        assertTrue(StorageStatsCore.buildTopLarge(items, limit = -5).isEmpty())
    }

    @Test fun topLargeTieBreaksByStableId() {
        val items = listOf(
            item("v:b", 1000, at(2026, 1, 1)),
            item("v:a", 1000, at(2026, 1, 2)),
            item("v:c", 1000, at(2026, 1, 3))
        )
        assertEquals(listOf("v:a", "v:b", "v:c"), StorageStatsCore.buildTopLarge(items).map { it.id })
    }

    @Test fun monthlyStatsSumCountsAndSortRecentFirst() {
        val items = listOf(
            item("v:1", 1000, at(2026, 10, 3)),
            item("v:2", 2000, at(2026, 10, 20)),
            item("v:3", 500, at(2026, 12, 1)),
            item("v:4", 400, at(2024, 1, 15)),
            item("v:5", 999, at(2026, 12, 31)),
            item("v:6", 777, 0L) // no date -> skipped
        )
        val stats = StorageStatsCore.buildMonthlyStats(items, utc)
        assertEquals(listOf("2026-12", "2026-10", "2024-01"), stats.map { it.month })
        assertEquals(2, stats[0].count)
        assertEquals(1499L, stats[0].bytes)
        assertEquals(2, stats[1].count)
        assertEquals(3000L, stats[1].bytes)
        assertEquals(1, stats[2].count)
        assertEquals(400L, stats[2].bytes)
        assertTrue(StorageStatsCore.buildMonthlyStats(emptyList(), utc).isEmpty())
    }

    @Test fun monthKeyUsesGivenZoneAndZeroPads() {
        // 2026-12-31 23:30 UTC is already 2027-01 in Seoul (UTC+9).
        val millis = ZonedDateTime.of(2026, 12, 31, 23, 30, 0, 0, utc).toInstant().toEpochMilli()
        assertEquals("2026-12", StorageStatsCore.monthKey(millis, utc))
        assertEquals("2027-01", StorageStatsCore.monthKey(millis, ZoneId.of("Asia/Seoul")))
        assertEquals("2026-01", StorageStatsCore.monthKey(at(2026, 1, 5), utc))
    }

    @Test fun totalsAndChartHelpers() {
        val items = listOf(
            item("v:1", 1000, at(2026, 10, 3)),
            item("v:2", 3000, at(2026, 12, 1))
        )
        assertEquals(4000L, StorageStatsCore.totalBytes(items))
        val stats = StorageStatsCore.buildMonthlyStats(items, utc)
        assertEquals(3000L, StorageStatsCore.maxMonthBytes(stats))
        assertEquals(0L, StorageStatsCore.maxMonthBytes(emptyList()))
        assertEquals("2026.12", StorageStatsCore.monthLabel("2026-12"))
        assertEquals(1f, StorageStatsCore.barFraction(3000, 3000), 0.0001f)
        assertEquals(0.5f, StorageStatsCore.barFraction(1500, 3000), 0.0001f)
        assertEquals(0.03f, StorageStatsCore.barFraction(1, 100000), 0.0001f)
        assertEquals(0f, StorageStatsCore.barFraction(0, 3000), 0.0001f)
        assertEquals(0f, StorageStatsCore.barFraction(100, 0), 0.0001f)
        assertEquals(1f, StorageStatsCore.barFraction(5000, 3000), 0.0001f)
    }

    @Test fun itemKeySeparatesImageAndVideoIds() {
        val image = item("external_primary:7", 100, at(2026, 1, 1), video = false)
        val video = item("external_primary:7", 100, at(2026, 1, 1), video = true)
        assertEquals("i:external_primary:7", image.key)
        assertEquals("v:external_primary:7", video.key)
        assertTrue(image.key != video.key)
    }
}
