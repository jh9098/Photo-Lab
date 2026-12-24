package com.photolab.personal.data

import android.content.Context
import android.os.Build
import java.security.MessageDigest

/** Private, revision-keyed hash checkpoint. No photo bytes are stored. */
internal class AnalysisCheckpoint(context: Context, enabled: Boolean) {
 private val prefs = if (enabled && Build.VERSION.SDK_INT >= 30)
  context.getSharedPreferences("exact_checkpoint_v1", Context.MODE_PRIVATE) else null
 private val pending = LinkedHashMap<String, String>()
 private fun key(asset: MediaAsset, version: String, metadata: List<Long>): String {
  val raw = listOf("sha256-v1", version, asset.assetId, asset.uri, metadata.joinToString(","))
   .joinToString("") { "${it.length}:$it" }
  return MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
   .joinToString("") { "%02x".format(it.toInt() and 255) }
 }
 fun get(asset: MediaAsset, version: String, metadata: List<Long>): String? {
  val store = prefs ?: return null
  val k = key(asset, version, metadata)
  return (pending[k] ?: store.getString(k, null))?.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
 }
 fun put(asset: MediaAsset, version: String, metadata: List<Long>, hash: String) {
  if (prefs == null) return
  pending[key(asset, version, metadata)] = hash
  if (pending.size >= 64) flush()
 }
 fun flush() {
  val store = prefs ?: return
  if (pending.isEmpty()) return
  val editor = store.edit()
  if (store.all.size + pending.size > 20000) editor.clear()
  pending.forEach { (k, v) -> editor.putString(k, v) }
  if (editor.commit()) pending.clear()
 }
}
