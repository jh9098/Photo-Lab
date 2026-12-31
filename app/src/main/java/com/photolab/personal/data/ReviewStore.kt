package com.photolab.personal.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class ReviewGroup(
    val type: String,
    val ids: List<String>,
    val recommended: String,
    val bytes: Map<String, Long>,
    val revisions: Map<String, Long> = emptyMap(),
    // DEV12: similar-photo groups (C) use explicit checkboxes. Only IDs the user checked are here;
    // default is empty (0 trash candidates). Radio groups (A/B/video) keep this empty.
    val trashIds: Set<String> = emptySet()
) {
    val key: String get() = groupKey(type, ids, bytes, revisions)

    companion object {
        // Group identity covers type, member IDs and each member's revision + size, so a saved
        // keep/selection or archived preview cannot be reused after a file is changed under the same ID.
        fun groupKey(type: String, ids: List<String>, bytes: Map<String, Long>, revisions: Map<String, Long>): String =
            MessageDigest.getInstance("SHA-256")
                .digest(buildString {
                    append(type)
                    for (id in ids.sorted()) {
                        append('\n').append(id)
                        append('|').append(revisions[id] ?: -1L)
                        append('|').append(bytes[id] ?: -1L)
                    }
                }.toByteArray())
                .joinToString("") { "%02x".format(it.toInt() and 255) }
    }
}

class ReviewStore(context: Context) {
    private val prefs = context.getSharedPreferences("review_v1", Context.MODE_PRIVATE)

    fun selected(g: ReviewGroup): String = prefs.getString(g.key, null)?.takeIf { it in g.ids } ?: g.recommended

    fun select(g: ReviewGroup, id: String) {
        require(id in g.ids)
        prefs.edit().putString(g.key, id).apply()
    }

    fun selections(groups: List<ReviewGroup>): Map<String, String> = groups.associate { it.key to selected(it) }

    fun save(groups: List<ReviewGroup>, meta: Map<String, AssetDisplayMeta> = emptyMap()) {
        // Keep the user's selection only for groups whose key (type + ids + revision + size) is unchanged.
        // Changed or removed groups lose their selection and fall back to the recommendation (re-review).
        // The snapshot array format ("type"/"ids"/"keep"/"bytes"/"rev") is unchanged from DEV09/DEV10;
        // display metadata is stored separately under "meta" so older snapshots still load (meta resolved
        // later from the Room/MediaStore lookup).
        val keepKeys = groups.map { it.key }.toSet()
        val preserved = prefs.all.filter { (key, value) -> key in keepKeys && value is String }
        val editor = prefs.edit().clear()
            .putString("snapshot", groupsJson(groups))
            .putString("meta", metaJson(meta))
        preserved.forEach { (key, value) -> editor.putString(key, value as String) }
        editor.apply()
    }

    fun load(): List<ReviewGroup> = runCatching {
        parseGroups(JSONArray(prefs.getString("snapshot", "[]")))
    }.getOrDefault(emptyList())

    fun loadMeta(): Map<String, AssetDisplayMeta> = runCatching {
        val text = prefs.getString("meta", null) ?: return emptyMap()
        val root = JSONObject(text)
        val result = HashMap<String, AssetDisplayMeta>()
        val keys = root.keys()
        while (keys.hasNext()) {
            val id = keys.next()
            val m = root.optJSONObject(id) ?: continue
            result[id] = AssetDisplayMeta(
                name = m.optString("name", ""),
                folder = m.optString("folder", ""),
                width = m.optInt("width", 0),
                height = m.optInt("height", 0),
                bytes = m.optLong("bytes", 0L),
                takenAt = if (m.has("takenAt") && !m.isNull("takenAt")) m.optLong("takenAt") else null,
                durationMs = m.optLong("dur", 0L)
            )
        }
        result
    }.getOrDefault(emptyMap())

    // Replace stored snapshot with the groups/selections of a verified backup.
    fun restore(snapshot: ReviewSnapshot) {
        val editor = prefs.edit().clear()
            .putString("snapshot", groupsJson(snapshot.groups))
            .putString("meta", metaJson(snapshot.meta))
        snapshot.selections.forEach { (key, id) -> editor.putString(key, id) }
        editor.apply()
    }

    fun clear() {
        prefs.edit().clear().apply()
    }

    companion object {
        fun groupsJson(groups: List<ReviewGroup>): String {
            val array = JSONArray()
            groups.forEach { g ->
                val bytes = JSONObject()
                g.bytes.forEach { (id, value) -> bytes.put(id, value) }
                val revisions = JSONObject()
                g.revisions.forEach { (id, value) -> revisions.put(id, value) }
                val obj = JSONObject()
                    .put("type", g.type)
                    .put("ids", JSONArray(g.ids))
                    .put("keep", g.recommended)
                    .put("bytes", bytes)
                    .put("rev", revisions)
                // Optional DEV12 key: only similar-photo groups store explicit trash checks.
                if (g.type == "C" && g.trashIds.isNotEmpty()) {
                    obj.put("trash", JSONArray(g.ids.filter { it in g.trashIds }))
                }
                array.put(obj)
            }
            return array.toString()
        }

        fun parseGroups(array: JSONArray): List<ReviewGroup> = List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val idsJson = o.getJSONArray("ids")
            val ids = List(idsJson.length()) { idsJson.getString(it) }
            val b = o.getJSONObject("bytes")
            val bytes = b.keys().asSequence().associateWith { b.getLong(it) }
            val revisions = if (o.has("rev")) {
                val r = o.getJSONObject("rev")
                r.keys().asSequence().associateWith { r.getLong(it) }
            } else emptyMap()
            val type = o.getString("type")
            val trashIds = LinkedHashSet<String>()
            if (type == "C" && o.has("trash")) {
                val t = o.optJSONArray("trash")
                if (t != null) {
                    for (i in 0 until t.length()) {
                        val id = t.optString(i, "")
                        if (id in ids) trashIds.add(id)
                    }
                }
            }
            ReviewGroup(type, ids, o.getString("keep"), bytes, revisions, trashIds)
        }

        fun metaJson(meta: Map<String, AssetDisplayMeta>): String {
            val root = JSONObject()
            meta.forEach { (id, m) ->
                val o = JSONObject()
                    .put("name", m.name)
                    .put("folder", m.folder)
                    .put("width", m.width)
                    .put("height", m.height)
                    .put("bytes", m.bytes)
                if (m.durationMs > 0L) o.put("dur", m.durationMs)
                if (m.takenAt != null) o.put("takenAt", m.takenAt)
                root.put(id, o)
            }
            return root.toString()
        }
    }
}
