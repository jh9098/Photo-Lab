package com.photolab.personal.data

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.security.MessageDigest

data class ReviewGroup(val type:String,val ids:List<String>,val recommended:String,val bytes:Map<String,Long>) {
 val key:String get() = MessageDigest.getInstance("SHA-256").digest((type+"\n"+ids.sorted().joinToString("\n")).toByteArray()).joinToString(""){ "%02x".format(it.toInt() and 255) }
}
class ReviewStore(context:Context) {
 private val prefs=context.getSharedPreferences("review_v1",Context.MODE_PRIVATE)
 fun selected(g:ReviewGroup):String = prefs.getString(g.key,null)?.takeIf{it in g.ids} ?: g.recommended
 fun select(g:ReviewGroup,id:String){require(id in g.ids);prefs.edit().putString(g.key,id).apply()}
 fun save(groups:List<ReviewGroup>){val a=JSONArray();groups.forEach{g->a.put(JSONObject().put("type",g.type).put("ids",JSONArray(g.ids)).put("keep",g.recommended).put("bytes",JSONObject(g.bytes)))};prefs.edit().clear().putString("snapshot",a.toString()).apply()}
 fun load():List<ReviewGroup> = runCatching {val a=JSONArray(prefs.getString("snapshot","[]"));List(a.length()){i->val o=a.getJSONObject(i);val ids=o.getJSONArray("ids");val b=o.getJSONObject("bytes");ReviewGroup(o.getString("type"),List(ids.length()){ids.getString(it)},o.getString("keep"),b.keys().asSequence().associateWith{b.getLong(it)})}}.getOrDefault(emptyList())
 fun clear(){prefs.edit().clear().apply()}
}
