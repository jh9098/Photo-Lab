package com.photolab.personal.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

// DEV14: JSON cache of classified photos inside the app's own files dir (no Room schema change, no external
// storage, no extra permission). Reopening the category screen shows the last result instantly without
// running ML Kit again. The cache is only written after a full-library analysis.
object CategoryCache {
    private const val FILE_NAME = "photo_category_cache.json"
    private const val VERSION = 1
    private const val MAX_CACHE_BYTES = 8L * 1024L * 1024L

    private fun file(context: Context): File = File(context.filesDir, FILE_NAME)

    fun load(context: Context): List<CategoryPhoto>? {
        val f = file(context)
        if (!f.exists() || f.length() <= 0L) return null
        return runCatching {
            val root = JSONObject(f.readText(Charsets.UTF_8))
            if (root.optInt("version", 0) != VERSION) return null
            val arr = root.optJSONArray("photos") ?: return null
            val out = ArrayList<CategoryPhoto>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val id = o.optString("id")
                if (id.isEmpty()) continue
                val cats = LinkedHashSet<PhotoCategory>()
                val catArr = o.optJSONArray("cats")
                if (catArr != null) {
                    for (j in 0 until catArr.length()) {
                        val cat = runCatching { PhotoCategory.valueOf(catArr.optString(j)) }.getOrNull()
                        if (cat != null) cats.add(cat)
                    }
                }
                val labels = ArrayList<PhotoLabel>()
                val labelArr = o.optJSONArray("labels")
                if (labelArr != null) {
                    for (j in 0 until labelArr.length()) {
                        val lo = labelArr.optJSONObject(j) ?: continue
                        labels.add(PhotoLabel(lo.optString("t"), lo.optDouble("c", 0.0).toFloat()))
                    }
                }
                out.add(
                    CategoryPhoto(
                        id = id,
                        name = o.optString("name"),
                        relativePath = o.optString("path"),
                        bytes = o.optLong("bytes", 0L),
                        takenAt = o.optLong("takenAt", 0L),
                        modifiedAt = o.optLong("modifiedAt", 0L),
                        categories = if (cats.isEmpty()) setOf(PhotoCategory.OTHER) else cats,
                        labels = labels,
                        faceCount = o.optInt("faces", 0).coerceAtLeast(0),
                        bothEyesClosed = o.optBoolean("eyesClosed", false)
                    )
                )
            }
            if (out.isEmpty()) null else out
        }.getOrNull()
    }

    fun save(context: Context, photos: List<CategoryPhoto>): Boolean {
        if (photos.isEmpty()) return false
        return runCatching {
            val arr = JSONArray()
            for (p in photos) {
                val o = JSONObject()
                o.put("id", p.id)
                o.put("name", p.name)
                o.put("path", p.relativePath)
                o.put("bytes", p.bytes)
                o.put("takenAt", p.takenAt)
                o.put("modifiedAt", p.modifiedAt)
                o.put("cats", JSONArray().apply { p.categories.forEach { put(it.name) } })
                o.put("labels", JSONArray().apply {
                    p.labels.forEach { l ->
                        put(JSONObject().apply {
                            put("t", l.text)
                            put("c", l.confidence.toDouble())
                        })
                    }
                })
                o.put("faces", p.faceCount)
                o.put("eyesClosed", p.bothEyesClosed)
                arr.put(o)
            }
            val root = JSONObject()
            root.put("version", VERSION)
            root.put("savedAt", System.currentTimeMillis())
            root.put("photos", arr)
            val text = root.toString()
            if (text.toByteArray(Charsets.UTF_8).size > MAX_CACHE_BYTES) return false
            file(context).writeText(text, Charsets.UTF_8)
            true
        }.getOrDefault(false)
    }
}
