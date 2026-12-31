package com.photolab.personal.data

import java.util.Locale

// Display-only metadata for one photo, stored with a snapshot/backup so results stay readable even when
// the Room index is empty (for example right after reinstalling the app and restoring a backup).
data class AssetDisplayMeta(
    val name: String = "",
    val folder: String = "",
    val width: Int = 0,
    val height: Int = 0,
    val bytes: Long = 0L,
    val takenAt: Long? = null,
    // DEV12: video duration in milliseconds (0 for photos). Optional "dur" key in backups.
    val durationMs: Long = 0L
)

// Full export/import payload: snapshot metadata + groups + keep selections + display metadata.
// The group model is identical to ReviewStore's snapshot format, and `ReviewGroup.key` (SHA-256 of
// type + sorted ids + revision + size) is recomputed on decode so restored selections keep working.
data class ReviewSnapshot(
    val version: Int = SnapshotBackup.CURRENT_VERSION,
    val exportedAt: Long = 0L,
    val appVersion: String = "",
    val groups: List<ReviewGroup> = emptyList(),
    val selections: Map<String, String> = emptyMap(),
    val meta: Map<String, AssetDisplayMeta> = emptyMap()
)

// Pure Kotlin JSON serializer/parser for backup files. No org.json / Android types, so JVM tests cover it.
// Corrupted or foreign files are rejected with a user-readable reason instead of throwing.
object SnapshotBackup {
    const val FORMAT = "photolab.review.backup"
    const val CURRENT_VERSION = 1
    const val MIME_TYPE = "application/json"
    const val MAX_TEXT_LENGTH = 24 * 1024 * 1024
    const val MAX_GROUPS = 20_000
    const val MAX_TOTAL_IDS = 100_000
    const val MAX_IDS_PER_GROUP = 200
    const val MAX_META_ENTRIES = 100_000
    const val MAX_DEPTH = 24

    sealed class DecodeResult {
        data class Success(val snapshot: ReviewSnapshot) : DecodeResult()
        data class Rejected(val reason: String) : DecodeResult()
    }

    fun encode(snapshot: ReviewSnapshot): String = buildString {
        append("{\n")
        append("  \"format\": ").append(quote(FORMAT)).append(",\n")
        append("  \"version\": ").append(snapshot.version).append(",\n")
        append("  \"exportedAt\": ").append(snapshot.exportedAt).append(",\n")
        append("  \"appVersion\": ").append(quote(snapshot.appVersion)).append(",\n")
        append("  \"groups\": [")
        snapshot.groups.forEachIndexed { index, group ->
            if (index > 0) append(',')
            append("\n    {")
            append("\"type\": ").append(quote(group.type))
            append(", \"ids\": ").append(stringArray(group.ids))
            append(", \"keep\": ").append(quote(group.recommended))
            append(", \"bytes\": ").append(longMap(group.bytes))
            append(", \"rev\": ").append(longMap(group.revisions))
            // Optional DEV12 key: similar-photo groups (C) store explicit trash checks only.
            if (group.type == "C" && group.trashIds.isNotEmpty()) {
                append(", \"trash\": ").append(stringArray(group.ids.filter { it in group.trashIds }))
            }
            append('}')
        }
        if (snapshot.groups.isNotEmpty()) append("\n  ")
        append("],\n")
        append("  \"selections\": ").append(stringMap(snapshot.selections)).append(",\n")
        append("  \"meta\": ")
        if (snapshot.meta.isEmpty()) {
            append("{}")
        } else {
            append("{\n")
            var first = true
            for ((id, m) in snapshot.meta) {
                if (!first) append(",\n")
                first = false
                append("    ").append(quote(id)).append(": {")
                append("\"name\": ").append(quote(m.name))
                append(", \"folder\": ").append(quote(m.folder))
                append(", \"width\": ").append(m.width)
                append(", \"height\": ").append(m.height)
                append(", \"bytes\": ").append(m.bytes)
                if (m.durationMs > 0L) append(", \"dur\": ").append(m.durationMs)
                if (m.takenAt != null) append(", \"takenAt\": ").append(m.takenAt)
                append('}')
            }
            append("\n  }")
        }
        append("\n}\n")
    }

    fun decode(raw: String): DecodeResult {
        if (raw.isBlank()) return DecodeResult.Rejected("백업 파일이 비어 있습니다")
        if (raw.length > MAX_TEXT_LENGTH) return DecodeResult.Rejected("백업 파일이 너무 큽니다")
        val root = try {
            JsonParser(raw).parseDocument()
        } catch (e: JsonError) {
            return DecodeResult.Rejected("JSON 형식이 올바르지 않습니다 (${e.message})")
        }
        val obj = root as? Map<*, *> ?: return DecodeResult.Rejected("JSON 형식이 올바르지 않습니다")
        val format = obj["format"] as? String ?: return DecodeResult.Rejected("Photo Lab 백업 파일이 아닙니다")
        if (format != FORMAT) return DecodeResult.Rejected("Photo Lab 백업 파일이 아닙니다")
        val version = (obj["version"] as? Long)?.toInt() ?: return DecodeResult.Rejected("백업 버전 정보가 없습니다")
        if (version < 1 || version > CURRENT_VERSION) return DecodeResult.Rejected("지원하지 않는 백업 버전입니다 (v$version)")
        val exportedAt = (obj["exportedAt"] as? Long) ?: 0L
        val appVersion = (obj["appVersion"] as? String) ?: ""

        val groupsRaw = obj["groups"] as? List<*> ?: return DecodeResult.Rejected("그룹 목록이 없습니다")
        if (groupsRaw.isEmpty()) return DecodeResult.Rejected("백업에 저장된 결과가 없습니다")
        if (groupsRaw.size > MAX_GROUPS) return DecodeResult.Rejected("그룹 수가 너무 많습니다")
        val groups = ArrayList<ReviewGroup>(groupsRaw.size)
        var totalIds = 0
        for (item in groupsRaw) {
            val g = item as? Map<*, *> ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            val type = g["type"] as? String ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            if (type != "A" && type != "B" && type != "C" && type != "V") return DecodeResult.Rejected("알 수 없는 그룹 유형입니다")
            val idsRaw = g["ids"] as? List<*> ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            if (idsRaw.size < 2 || idsRaw.size > MAX_IDS_PER_GROUP) return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            val ids = ArrayList<String>(idsRaw.size)
            for (idValue in idsRaw) {
                val id = idValue as? String ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                if (id.isEmpty()) return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                ids.add(id)
            }
            if (ids.distinct().size != ids.size) return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            val keep = g["keep"] as? String ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            if (keep !in ids) return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            val bytesRaw = g["bytes"] as? Map<*, *> ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
            val bytes = HashMap<String, Long>()
            for (id in ids) {
                val value = bytesRaw[id] as? Long ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                if (value < 0L) return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                bytes[id] = value
            }
            val revisions = HashMap<String, Long>()
            val revValue = g["rev"]
            if (revValue != null) {
                val revRaw = revValue as? Map<*, *> ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                for (id in ids) {
                    val value = revRaw[id] ?: continue
                    val number = value as? Long ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                    revisions[id] = number
                }
            }
            val trashIds = LinkedHashSet<String>()
            val trashValue = g["trash"]
            if (trashValue != null) {
                val trashRaw = trashValue as? List<*> ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                for (idValue in trashRaw) {
                    val id = idValue as? String ?: return DecodeResult.Rejected("그룹 데이터가 손상되었습니다")
                    // Only similar-photo groups use explicit checks; IDs outside the group are ignored.
                    if (type == "C" && id in ids) trashIds.add(id)
                }
            }
            totalIds += ids.size
            if (totalIds > MAX_TOTAL_IDS) return DecodeResult.Rejected("사진 수가 너무 많습니다")
            groups.add(ReviewGroup(type, ids, keep, bytes, revisions, trashIds))
        }

        val selections = HashMap<String, String>()
        val selValue = obj["selections"]
        val selRaw: Map<*, *>? = if (selValue == null) null else (selValue as? Map<*, *> ?: return DecodeResult.Rejected("선택 데이터가 손상되었습니다"))
        if (selRaw != null) {
            val byKey = groups.associateBy { it.key }
            for ((rawKey, rawValue) in selRaw) {
                val key = rawKey as? String ?: continue
                val id = rawValue as? String ?: return DecodeResult.Rejected("선택 데이터가 손상되었습니다")
                val group = byKey[key] ?: continue
                if (id in group.ids) selections[key] = id
            }
        }

        val meta = HashMap<String, AssetDisplayMeta>()
        val metaValue = obj["meta"]
        val metaRaw: Map<*, *>? = if (metaValue == null) null else (metaValue as? Map<*, *> ?: return DecodeResult.Rejected("메타데이터가 손상되었습니다"))
        if (metaRaw != null) {
            if (metaRaw.size > MAX_META_ENTRIES) return DecodeResult.Rejected("메타데이터가 너무 많습니다")
            for ((rawId, rawMeta) in metaRaw) {
                val id = rawId as? String ?: continue
                if (rawMeta == null) continue
                val m = rawMeta as? Map<*, *> ?: return DecodeResult.Rejected("메타데이터가 손상되었습니다")
                val name = m["name"] as? String ?: ""
                val folder = m["folder"] as? String ?: ""
                val width = ((m["width"] as? Long) ?: 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                val height = ((m["height"] as? Long) ?: 0L).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()
                val bytes = ((m["bytes"] as? Long) ?: 0L).coerceAtLeast(0L)
                val takenAt = when (val taken = m["takenAt"]) {
                    null -> null
                    is Long -> taken
                    else -> return DecodeResult.Rejected("메타데이터가 손상되었습니다")
                }
                val durationMs = when (val dur = m["dur"]) {
                    null -> 0L
                    is Long -> dur.coerceAtLeast(0L)
                    else -> return DecodeResult.Rejected("메타데이터가 손상되었습니다")
                }
                meta[id] = AssetDisplayMeta(name, folder, width, height, bytes, takenAt, durationMs)
            }
        }
        return DecodeResult.Success(ReviewSnapshot(version, exportedAt, appVersion, groups, selections, meta))
    }

    private fun stringArray(values: List<String>): String = buildString {
        append('[')
        values.forEachIndexed { index, value ->
            if (index > 0) append(", ")
            append(quote(value))
        }
        append(']')
    }

    private fun longMap(values: Map<String, Long>): String = buildString {
        append('{')
        var first = true
        for ((key, value) in values) {
            if (!first) append(", ")
            first = false
            append(quote(key)).append(": ").append(value)
        }
        append('}')
    }

    private fun stringMap(values: Map<String, String>): String = buildString {
        append('{')
        var first = true
        for ((key, value) in values) {
            if (!first) append(", ")
            first = false
            append(quote(key)).append(": ").append(quote(value))
        }
        append('}')
    }

    private fun quote(value: String): String = buildString(value.length + 2) {
        append('"')
        for (ch in value) {
            when (ch) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> if (ch < ' ') append(String.format(Locale.US, "\\u%04x", ch.code)) else append(ch)
            }
        }
        append('"')
    }

    private class JsonError(message: String) : Exception(message)

    private class JsonParser(private val text: String) {
        private var pos = 0
        private var depth = 0

        fun parseDocument(): Any? {
            skipWhitespace()
            val value = parseValue()
            skipWhitespace()
            if (pos != text.length) throw JsonError("불필요한 문자")
            return value
        }

        private fun parseValue(): Any? {
            if (++depth > SnapshotBackup.MAX_DEPTH) throw JsonError("중첩이 너무 깊습니다")
            try {
                skipWhitespace()
                if (pos >= text.length) throw JsonError("예상치 못한 끝")
                return when (val ch = text[pos]) {
                    '{' -> parseObject()
                    '[' -> parseArray()
                    '"' -> parseString()
                    't' -> parseLiteral("true", true)
                    'f' -> parseLiteral("false", false)
                    'n' -> parseLiteral("null", null)
                    else -> if (ch == '-' || ch in '0'..'9') parseNumber() else throw JsonError("알 수 없는 문자")
                }
            } finally {
                depth--
            }
        }

        private fun parseLiteral(literal: String, value: Any?): Any? {
            if (!text.startsWith(literal, pos)) throw JsonError("잘못된 리터럴")
            pos += literal.length
            return value
        }

        private fun parseObject(): Map<String, Any?> {
            pos++ // '{'
            val map = LinkedHashMap<String, Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == '}') {
                pos++
                return map
            }
            while (true) {
                skipWhitespace()
                if (pos >= text.length || text[pos] != '"') throw JsonError("객체 키가 필요합니다")
                val key = parseString()
                skipWhitespace()
                if (pos >= text.length || text[pos] != ':') throw JsonError("':'가 필요합니다")
                pos++
                val value = parseValue()
                map[key] = value
                skipWhitespace()
                if (pos >= text.length) throw JsonError("예상치 못한 끝")
                when (text[pos]) {
                    ',' -> pos++
                    '}' -> {
                        pos++
                        return map
                    }
                    else -> throw JsonError("',' 또는 '}'가 필요합니다")
                }
            }
        }

        private fun parseArray(): List<Any?> {
            pos++ // '['
            val list = ArrayList<Any?>()
            skipWhitespace()
            if (pos < text.length && text[pos] == ']') {
                pos++
                return list
            }
            while (true) {
                list.add(parseValue())
                skipWhitespace()
                if (pos >= text.length) throw JsonError("예상치 못한 끝")
                when (text[pos]) {
                    ',' -> pos++
                    ']' -> {
                        pos++
                        return list
                    }
                    else -> throw JsonError("',' 또는 ']'가 필요합니다")
                }
            }
        }

        private fun parseString(): String {
            pos++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (pos >= text.length) throw JsonError("문자열이 끝나지 않았습니다")
                val ch = text[pos++]
                when {
                    ch == '"' -> return sb.toString()
                    ch == '\\' -> {
                        if (pos >= text.length) throw JsonError("이스케이프가 잘못되었습니다")
                        when (text[pos++]) {
                            '"' -> sb.append('"')
                            '\\' -> sb.append('\\')
                            '/' -> sb.append('/')
                            'b' -> sb.append('\b')
                            'f' -> sb.append('\u000C')
                            'n' -> sb.append('\n')
                            'r' -> sb.append('\r')
                            't' -> sb.append('\t')
                            'u' -> {
                                if (pos + 4 > text.length) throw JsonError("유니코드 이스케이프가 잘못되었습니다")
                                val hex = text.substring(pos, pos + 4)
                                val code = hex.toIntOrNull(16) ?: throw JsonError("유니코드 이스케이프가 잘못되었습니다")
                                sb.append(code.toChar())
                                pos += 4
                            }
                            else -> throw JsonError("알 수 없는 이스케이프")
                        }
                    }
                    ch < ' ' -> throw JsonError("문자열에 제어 문자가 있습니다")
                    else -> sb.append(ch)
                }
            }
        }

        private fun parseNumber(): Any {
            val start = pos
            if (text[pos] == '-') pos++
            if (pos >= text.length) throw JsonError("숫자가 잘못되었습니다")
            if (text[pos] == '0') {
                pos++
            } else if (text[pos] in '1'..'9') {
                while (pos < text.length && text[pos] in '0'..'9') pos++
            } else {
                throw JsonError("숫자가 잘못되었습니다")
            }
            var isInteger = true
            if (pos < text.length && text[pos] == '.') {
                isInteger = false
                pos++
                if (pos >= text.length || text[pos] !in '0'..'9') throw JsonError("숫자가 잘못되었습니다")
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            if (pos < text.length && (text[pos] == 'e' || text[pos] == 'E')) {
                isInteger = false
                pos++
                if (pos < text.length && (text[pos] == '+' || text[pos] == '-')) pos++
                if (pos >= text.length || text[pos] !in '0'..'9') throw JsonError("숫자가 잘못되었습니다")
                while (pos < text.length && text[pos] in '0'..'9') pos++
            }
            val token = text.substring(start, pos)
            if (isInteger) token.toLongOrNull()?.let { return it }
            return token.toDoubleOrNull() ?: throw JsonError("숫자가 잘못되었습니다")
        }

        private fun skipWhitespace() {
            while (pos < text.length) {
                val c = text[pos]
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++ else break
            }
        }
    }
}
