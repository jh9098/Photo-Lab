package com.photolab.personal.data
import java.io.InputStream
import java.security.MessageDigest

data class ExactItem(val id:String,val bytes:Long,val favorite:Boolean=false,val camera:Boolean=false,val revision:Long=0)
data class ExactGroup(val hash:String,val keep:ExactItem,val members:List<ExactItem>) { val potentialBytes:Long get() = members.filter { it.id != keep.id }.sumOf { it.bytes } }
object ExactCore {
 fun digest(input:InputStream, expected:Long, check:()->Unit = {}):String? {
  val md=MessageDigest.getInstance("SHA-256"); val buffer=ByteArray(128*1024); var total=0L
  while(true){ check(); val n=input.read(buffer); if(n<0) break; if(n==0) continue; total+=n; if(total>expected)return null; md.update(buffer,0,n) }
  return if(total==expected) md.digest().joinToString(""){ "%02x".format(it.toInt() and 255) } else null
 }
 fun groups(items:List<Pair<ExactItem,String>>):List<ExactGroup> = items.groupBy { it.first.bytes to it.second }.values.filter { it.size>1 }.map { rows ->
  val members=rows.map { it.first }.sortedWith(compareByDescending<ExactItem>{it.favorite}.thenByDescending{it.camera}.thenBy{it.id})
  ExactGroup(rows.first().second,members.first(),members)
 }.sortedBy { it.keep.id }
}
