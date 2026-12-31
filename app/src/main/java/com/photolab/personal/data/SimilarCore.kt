package com.photolab.personal.data

data class SimilarItem(val id:String,val takenAt:Long?,val pixels:Long,val favorite:Boolean,val camera:Boolean,val bytes:Long,val revision:Long=0)
data class SimilarGroup(val type:String,val keep:SimilarItem,val members:List<SimilarItem>)
data class VisualPair(val first:String,val second:String,val score:Double)
object SimilarCore {
 fun classify(score:Double,near:Boolean):String? = when { score>=.97 -> "B"; score>= (if(near) .80 else .90) -> "C"; else -> null }
 fun groups(items:List<SimilarItem>,edges:List<VisualPair>,type:String,blocked:Set<String> = emptySet(),maxSize:Int=30):List<SimilarGroup>{
  require(maxSize>=2)
  val byId=items.associateBy{it.id};val adjacency=HashMap<String,MutableSet<String>>()
  for(e in edges){if(e.first==e.second || e.first in blocked || e.second in blocked || e.first !in byId || e.second !in byId)continue;adjacency.getOrPut(e.first){HashSet()}.add(e.second);adjacency.getOrPut(e.second){HashSet()}.add(e.first)}
  val order=compareByDescending<SimilarItem>{it.favorite}.thenByDescending{it.pixels}.thenByDescending{it.camera}.thenBy{it.id}
  val used=blocked.toMutableSet();val result=ArrayList<SimilarGroup>()
  for(seed in items.sortedWith(order)){if(seed.id in used)continue;val members=mutableListOf(seed)
   for(candidate in adjacency[seed.id].orEmpty().mapNotNull{byId[it]}.sortedWith(order)){if(members.size>=maxSize)break;if(candidate.id !in used && members.all{candidate.id in adjacency[it.id].orEmpty()})members.add(candidate)}
   if(members.size>1){used.addAll(members.map{it.id});result.add(SimilarGroup(type,seed,members))}
  };return result
 }
}
