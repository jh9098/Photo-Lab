package com.photolab.personal.data
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.*

data class ExactResult(val groups:List<ExactGroup>,val errors:Int,val processed:Int,val listChanged:Boolean=false)
class ExactAnalyzer(private val context:Context){
 suspend fun analyze(checkScope:()->Boolean, progress:suspend (Int,Int)->Unit):ExactResult = withContext(Dispatchers.IO){
  val resolver=context.contentResolver
  val volumes=MediaStore.getExternalVolumeNames(context).sorted()
  fun versions()=volumes.associateWith { if(Build.VERSION.SDK_INT>=30) MediaStore.getVersion(context,it) else MediaStore.getVersion(context) }
  fun generations()=if(Build.VERSION.SDK_INT>=30) volumes.associateWith { MediaStore.getGeneration(context,it) } else emptyMap()
  val initialVersions=versions(); val initialGenerations=generations()
  // Volume list change (SD card/volume attached or detached) aborts. Any other MediaStore tick (generation/version)
  // is only a warning: each candidate is still verified per file via before/after metadata, so changed items are excluded.
  fun collectionStatus():CollectionChangePolicy.Status {
   val current=MediaStore.getExternalVolumeNames(context).sorted()
   if(current!=volumes) return CollectionChangePolicy.Status.VOLUMES_CHANGED
   return CollectionChangePolicy.evaluate(volumes,current,initialVersions,versions(),initialGenerations,generations())
  }
  val ctx=currentCoroutineContext()
  fun check(){ctx.ensureActive(); if(!checkScope())throw SecurityException("권한 변경")}
  fun metadata(uri:Uri):List<Long>? { val cols=if(Build.VERSION.SDK_INT>=30) arrayOf("_size","date_modified","generation_modified","generation_added") else arrayOf("_size","date_modified","date_added"); return resolver.query(uri,cols,null,null,null)?.use { c -> if(c.moveToFirst()) cols.indices.map { c.getLong(it) } else null } }
  val candidates=PhotoDatabase.get(context).mediaDao().exactCandidates(); val hashed=ArrayList<Pair<ExactItem,String>>(); var errors=0; var done=0
  for(a in candidates){ check(); val uri=Uri.parse(a.uri)
   val hash=try { val before=metadata(uri); if(before==null || before[0]!=a.bytes || before[1]*1000!=a.modifiedAt || (Build.VERSION.SDK_INT>=30 && (before[2]!=a.revision || before[3]!=a.generationAdded))) null else {
    val h=resolver.openInputStream(uri)?.use { ExactCore.digest(it,a.bytes,::check) }; if(metadata(uri)==before) h else null
   } } catch(e:java.io.IOException){null} catch(e:SecurityException){check();null}
   if(hash==null)errors++ else hashed.add(ExactItem(a.assetId,a.bytes,a.favorite==true,a.relativePath?.startsWith("DCIM/Camera/",true)==true,a.revision) to hash)
   done++; if(done%10==0 || done==candidates.size)progress(done,candidates.size)
  }
  check(); val status=collectionStatus()
  if(CollectionChangePolicy.mustAbort(status)) error("사진 저장 볼륨이 변경됨: 다시 분석하세요")
  ExactResult(ExactCore.groups(hashed),errors,done,status==CollectionChangePolicy.Status.PARTIAL_CHANGE)
 }
}
