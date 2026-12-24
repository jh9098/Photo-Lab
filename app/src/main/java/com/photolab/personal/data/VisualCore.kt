package com.photolab.personal.data
import kotlin.math.*
data class VisualFeature(val p:Long,val d:Long,val gray:DoubleArray,val hist:DoubleArray,val ratio:Double)
object VisualCore {
 private val cosines=Array(8){u->DoubleArray(32){x->cos((2*x+1)*u*PI/64)}}
 fun feature(rgb:IntArray,ratio:Double):VisualFeature {
  require(rgb.size==1024 && ratio>0)
  val gray=DoubleArray(1024); val hist=DoubleArray(24)
  for(i in rgb.indices){val r=rgb[i] shr 16 and 255;val g=rgb[i] shr 8 and 255;val b=rgb[i] and 255;gray[i]=.299*r+.587*g+.114*b;hist[r/32]++;hist[8+g/32]++;hist[16+b/32]++}
  val tmp=Array(32){y->DoubleArray(8){u->(0..31).sumOf{x->gray[y*32+x]*cosines[u][x]}}}
  val coeff=DoubleArray(64){i->(0..31).sumOf{y->tmp[y][i%8]*cosines[i/8][y]}}
  val median=coeff.drop(1).sorted()[31];var p=0L;var d=0L
  for(i in 1..63)if(coeff[i]>median)p=p or (1L shl i)
  for(y in 0..7)for(x in 0..7)if(gray[(y*4+2)*32+x*3+2]>gray[(y*4+2)*32+(x+1)*3+2])d=d or (1L shl (y*8+x))
  return VisualFeature(p,d,gray,DoubleArray(24){hist[it]/1024},ratio)
 }
 fun distance(a:Long,b:Long)=java.lang.Long.bitCount(a xor b)
 fun score(a:VisualFeature,b:VisualFeature):Double {
  if(abs(ln(a.ratio/b.ratio))>.04)return 0.0
  if(a.hist.indices.sumOf{abs(a.hist[it]-b.hist[it])}/6>.12)return 0.0
  val ma=a.gray.average();val mb=b.gray.average();var va=0.0;var vb=0.0;var cov=0.0
  for(i in a.gray.indices){val x=a.gray[i]-ma;val y=b.gray[i]-mb;va+=x*x;vb+=y*y;cov+=x*y}
  va/=1024;vb/=1024;cov/=1024
  if(min(va,vb)<25)return 0.0
  return ((2*ma*mb+6.5025)*(2*cov+58.5225))/((ma*ma+mb*mb+6.5025)*(va+vb+58.5225))
 }
}
class HammingIndex {
 private class Node(val hash:Long,val ids:MutableList<Int>,val children:MutableMap<Int,Node> = HashMap())
 private var root:Node?=null
 fun add(hash:Long,id:Int){var n=root ?: run{root=Node(hash,mutableListOf(id));return};while(true){val d=VisualCore.distance(hash,n.hash);if(d==0){n.ids.add(id);return};val next=n.children[d];if(next==null){n.children[d]=Node(hash,mutableListOf(id));return};n=next}}
 fun find(hash:Long,radius:Int):List<Int>{val out=ArrayList<Int>();val queue=java.util.ArrayDeque<Node>();root?.let{queue.add(it)};while(queue.isNotEmpty()){val n=queue.removeLast();val d=VisualCore.distance(hash,n.hash);if(d<=radius)out.addAll(n.ids);for((k,v) in n.children)if(k in (d-radius)..(d+radius))queue.add(v)};return out}
}
