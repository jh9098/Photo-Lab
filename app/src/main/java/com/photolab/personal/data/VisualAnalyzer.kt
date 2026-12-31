package com.photolab.personal.data
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.*
data class VisualResult(val pairs:List<VisualPair>,val errors:Int,val truncated:Boolean,val similarPairs:List<VisualPair>,val groups:List<SimilarGroup>)
class VisualAnalyzer(private val context:Context){
 suspend fun analyze(exact:ExactResult,checkScope:()->Boolean,progress:suspend(Int,Int)->Unit):VisualResult=withContext(Dispatchers.IO){
  val volumes=MediaStore.getExternalVolumeNames(context)
  fun stamp()=volumes.associateWith{if(Build.VERSION.SDK_INT>=30) MediaStore.getVersion(context,it) to MediaStore.getGeneration(context,it) else MediaStore.getVersion(context) to 0L}
  val initial=stamp();val ctx=currentCoroutineContext();fun check(){ctx.ensureActive();if(!checkScope())throw SecurityException("권한 변경")}
  val excluded=exact.groups.flatMap{g->g.members.filter{it.id!=g.keep.id}.map{it.id}}.toHashSet()
  val assets=PhotoDatabase.get(context).mediaDao().visualCandidates().filter{it.assetId !in excluded}.sortedBy{it.takenAt ?: Long.MAX_VALUE}
  val p=HammingIndex();val d=HammingIndex();val features=ArrayList<VisualFeature>();val ids=ArrayList<String>();val pairs=ArrayList<VisualPair>();val similar=ArrayList<VisualPair>();val times=ArrayList<Long?>();val recent=java.util.ArrayDeque<Int>();var errors=0;var truncated=false
  for((i,a) in assets.withIndex()){check();val f=try{
   var ratio=1.0
   val bitmap=ImageDecoder.decodeBitmap(ImageDecoder.createSource(context.contentResolver,Uri.parse(a.uri))){decoder,info,_->ratio=info.size.width.toDouble()/info.size.height;decoder.allocator=ImageDecoder.ALLOCATOR_SOFTWARE;decoder.setTargetSize(32,32)}
   try{val rgb=IntArray(1024);bitmap.getPixels(rgb,0,32,0,0,32,32);VisualCore.feature(rgb,ratio)}finally{bitmap.recycle()}
  }catch(e:java.io.IOException){null}catch(e:SecurityException){check();null}catch(e:IllegalArgumentException){null}
  if(f==null)errors++ else {val time=a.takenAt?.takeIf{it>0};while(recent.isNotEmpty() && (time==null || time-(times[recent.first] ?: 0)>120000))recent.removeFirst()
   val candidates=(p.find(f.p,8)+d.find(f.d,8)+recent.toList()).distinct();for(j in candidates){check();val score=VisualCore.score(f,features[j]);val near=time!=null && times[j]?.let{kotlin.math.abs(time-it)<=120000}==true;val type=SimilarCore.classify(score,near);if(type!=null){val target=if(type=="B")pairs else similar;if(target.size<10000)target.add(VisualPair(ids[j],a.assetId,score))else truncated=true}};val index=features.size;p.add(f.p,index);d.add(f.d,index);features.add(f);ids.add(a.assetId);times.add(time);if(time!=null)recent.add(index)}
  if(i%20==0 || i==assets.lastIndex)progress(i+1,assets.size)
  };check();if(MediaStore.getExternalVolumeNames(context)!=volumes || stamp()!=initial)error("사진 목록 변경: 다시 분석하세요");val items=assets.map{SimilarItem(it.assetId,it.takenAt,it.width.toLong()*it.height,it.favorite==true,it.relativePath?.startsWith("DCIM/Camera",true)==true,it.bytes,it.revision)}
  val blocked=exact.groups.flatMap{it.members}.map{it.id}.toSet();val b=SimilarCore.groups(items,pairs,"B",blocked);val c=SimilarCore.groups(items,similar,"C",blocked+b.flatMap{it.members}.map{it.id});VisualResult(pairs,errors,truncated,similar,b+c)
 }
}
