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
    val revisions: Map<String, Long> = emptyMap()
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

    fun save(groups: List<ReviewGroup>) {
        val array = JSONArray()
        groups.forEach { g ->
            val bytes = JSONObject()
            g.bytes.forEach { (id, value) -> bytes.put(id, value) }
            val revisions = JSONObject()
            g.revisions.forEach { (id, value) -> revisions.put(id, value) }
            array.put(
                JSONObject()
                    .put("type", g.type)
                    .put("ids", JSONArray(g.ids))
                    .put("keep", g.recommended)
                    .put("bytes", bytes)
                    .put("rev", revisions)
            )
        }
        // Keep the user's selection only for groups whose key (type + ids + revision + size) is unchanged.
        // Changed or removed groups lose their selection and fall back to the recommendation (re-review).
        val keepKeys = groups.map { it.key }.toSet()
        val preserved = prefs.all.filter { (key, value) -> key in keepKeys && value is String }
        val editor = prefs.edit().clear().putString("snapshot", array.toString())
        preserved.forEach { (key, value) -> editor.putString(key, value as String) }
        editor.apply()
    }

    fun load(): List<ReviewGroup> = runCatching {
        val array = JSONArray(prefs.getString("snapshot", "[]"))
        List(array.length()) { i ->
            val o = array.getJSONObject(i)
            val idsJson = o.getJSONArray("ids")
            val ids = List(idsJson.length()) { idsJson.getString(it) }
            val b = o.getJSONObject("bytes")
            val bytes = b.keys().asSequence().associateWith { b.getLong(it) }
            val revisions = if (o.has("rev")) {
                val r = o.getJSONObject("rev")
                r.keys().asSequence().associateWith { r.getLong(it) }
            } else emptyMap()
            ReviewGroup(o.getString("type"), ids, o.getString("keep"), bytes, revisions)
        }
    }.getOrDefault(emptyList())

    fun clear() {
        prefs.edit().clear().apply()
    }
}
