package com.photolab.personal.data

import java.time.Instant
import java.time.ZoneId
import java.util.Locale

// Pure Kotlin display helpers (no Android types) so JVM unit tests cover them.
object DisplayFormat {
    private const val KB = 1024L
    private const val MB = 1024L * 1024L
    private const val GB = 1024L * 1024L * 1024L

    fun formatBytes(bytes: Long): String = when {
        bytes <= 0L -> "0 B"
        bytes < KB -> "$bytes B"
        bytes < MB -> String.format(Locale.US, "%.1f KB", bytes.toDouble() / KB)
        bytes < GB -> String.format(Locale.US, "%.1f MB", bytes.toDouble() / MB)
        else -> String.format(Locale.US, "%.2f GB", bytes.toDouble() / GB)
    }

    // Original-keep basis for radio groups (A/B/video): bytes of every group member except the recommended keep item.
    // Similar-photo groups (C) use explicit checkboxes, so only the checked trash IDs count as reclaimable.
    fun reclaimableBytes(groups: List<ReviewGroup>, type: String? = null): Long =
        groups.filter { type == null || it.type == type }.sumOf { group ->
            if (group.type == "C") {
                group.ids.filter { it in group.trashIds }.sumOf { id -> group.bytes[id] ?: 0L }
            } else {
                group.ids.filter { it != group.recommended }.sumOf { id -> group.bytes[id] ?: 0L }
            }
        }

    fun bytesExcept(group: ReviewGroup, keepId: String): Long =
        group.ids.filter { it != keepId }.sumOf { id -> group.bytes[id] ?: 0L }

    fun bytesForIds(ids: Collection<String>, groups: List<ReviewGroup>): Long {
        val bytesById = HashMap<String, Long>()
        for (group in groups) for (id in group.ids) bytesById[id] = group.bytes[id] ?: 0L
        return ids.distinct().sumOf { bytesById[it] ?: 0L }
    }

    fun typeLabel(type: String): String = when (type) {
        "A" -> "완전 중복"
        "B" -> "변형 중복"
        "C" -> "유사 사진"
        "V" -> "동영상 중복"
        else -> "기타"
    }

    fun typeShortLabel(type: String): String = when (type) {
        "A" -> "완전"
        "B" -> "변형"
        "C" -> "유사"
        "V" -> "동영상"
        else -> "기타"
    }

    fun countLabel(count: Int): String = String.format(Locale.US, "%,d", count)

    fun resolutionLabel(width: Int, height: Int): String = if (width > 0 && height > 0) "${width}×${height}" else ""

    fun formatDate(epochMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis == null || epochMillis <= 0L) return ""
        val d = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalDate()
        return String.format(Locale.US, "%04d-%02d-%02d", d.year, d.monthValue, d.dayOfMonth)
    }

    fun formatDateTime(epochMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String {
        if (epochMillis == null || epochMillis <= 0L) return ""
        val t = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return String.format(Locale.US, "%04d-%02d-%02d %02d:%02d", t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute)
    }

    fun fileStamp(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String {
        val t = Instant.ofEpochMilli(epochMillis).atZone(zone)
        return String.format(Locale.US, "%04d%02d%02d-%02d%02d", t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute)
    }

    fun backupFileName(epochMillis: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        "photolab-backup-${fileStamp(epochMillis, zone)}.json"

    // Short, human-friendly folder label: "DCIM/Camera/" -> "카메라", "Pictures/KakaoTalk/" -> "카카오톡".
    fun folderLabel(path: String?): String {
        val cleaned = path?.replace('\\', '/')?.trim()?.trim('/') ?: ""
        if (cleaned.isEmpty()) return "기타"
        val last = cleaned.substringAfterLast('/').trim()
        val mapped = mapFolderName(last) ?: mapFolderInPath(cleaned)
        if (mapped != null) return mapped
        val fallback = last.ifEmpty { cleaned }
        return if (fallback.length > 14) fallback.take(13) + "…" else fallback
    }

    private fun mapFolderName(name: String): String? {
        val t = name.lowercase(Locale.US)
        if (t.isEmpty()) return null
        return when {
            t.contains("kakaotalk") || t.contains("kakao") -> "카카오톡"
            t.contains("screenshot") -> "스크린샷"
            t.contains("camera") -> "카메라"
            t.contains("download") -> "다운로드"
            t.contains("whatsapp") -> "왓츠앱"
            t.contains("telegram") -> "텔레그램"
            t.contains("instagram") -> "인스타그램"
            t.contains("snapchat") -> "스냅챗"
            t.contains("facebook") || t.contains("messenger") -> "페이스북"
            t.contains("naverband") || t == "band" -> "밴드"
            t.contains("naver") -> "네이버"
            t.contains("my files") -> "내 파일"
            t.contains("document") -> "문서"
            t == "dcim" -> "DCIM"
            t.contains("picture") || t == "photo" || t == "photos" -> "사진"
            t.contains("movie") || t.contains("video") -> "동영상"
            t.contains("music") || t.contains("audio") -> "음악"
            else -> null
        }
    }

    private fun mapFolderInPath(path: String): String? {
        val t = path.lowercase(Locale.US)
        return when {
            t.contains("kakaotalk") || t.contains("kakao") -> "카카오톡"
            t.contains("whatsapp") -> "왓츠앱"
            t.contains("telegram") -> "텔레그램"
            t.contains("instagram") -> "인스타그램"
            t.contains("snapchat") -> "스냅챗"
            t.contains("naverband") -> "밴드"
            t.contains("screenshot") -> "스크린샷"
            t.contains("/camera/") || t.endsWith("/camera") -> "카메라"
            t.contains("download") -> "다운로드"
            else -> null
        }
    }

    fun metaLine(meta: AssetDisplayMeta?): String {
        if (meta == null) return ""
        val parts = ArrayList<String>(4)
        if (meta.durationMs > 0L) parts.add(VideoCore.formatDuration(meta.durationMs))
        resolutionLabel(meta.width, meta.height).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        if (meta.bytes > 0L) parts.add(formatBytes(meta.bytes))
        formatDate(meta.takenAt).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
        return parts.joinToString(" · ")
    }

    fun fileName(meta: AssetDisplayMeta?): String =
        meta?.name?.trim()?.takeIf { it.isNotEmpty() } ?: "이름 없는 사진"
}
