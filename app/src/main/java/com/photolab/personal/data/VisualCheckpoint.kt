package com.photolab.personal.data
import android.content.Context
import android.os.Build
import android.util.AtomicFile
import java.io.*
import java.security.MessageDigest

internal class VisualCheckpoint(context:Context, enabled:Boolean){
 private val dir=if(enabled && Build.VERSION.SDK_INT>=30) File(context.noBackupFilesDir,"visual_checkpoint_v1").takeIf{it.isDirectory || it.mkdirs()} else null
 private fun file(a:MediaAsset,version:String,metadata:List<Long>):AtomicFile? {
  val root=dir ?: return null
  val key=listOf("visual-v1",version,a.assetId,a.uri,metadata.joinToString(",")).joinToString(""){"${it.length}:$it"}
  val name=MessageDigest.getInstance("SHA-256").digest(key.toByteArray(Charsets.UTF_8)).joinToString(""){"%02x".format(it.toInt() and 255)}
  return AtomicFile(File(root,name))
 }
 fun get(a:MediaAsset,v:String,m:List<Long>):VisualFeature?=try{
  file(a,v,m)?.openRead()?.use{raw-> DataInputStream(BufferedInputStream(raw)).use{d->
   if(d.readInt()!=1) return null
   val p=d.readLong();val h=d.readLong();val ratio=d.readDouble();val gray=DoubleArray(1024){d.readDouble()};val hist=DoubleArray(24){d.readDouble()}
   if(d.read()!=-1 || !ratio.isFinite() || ratio<=0 || gray.any{!it.isFinite() || it<0 || it>255} || hist.any{!it.isFinite() || it<0 || it>1}) null else VisualFeature(p,h,gray,hist,ratio)
  }}
 }catch(e:IOException){null}
 fun put(a:MediaAsset,v:String,m:List<Long>,f:VisualFeature){
  val target=file(a,v,m) ?: return
  val raw=try{target.startWrite()}catch(e:IOException){return}
  try{val d=DataOutputStream(BufferedOutputStream(raw));d.writeInt(1);d.writeLong(f.p);d.writeLong(f.d);d.writeDouble(f.ratio);f.gray.forEach{d.writeDouble(it)};f.hist.forEach{d.writeDouble(it)};d.flush();target.finishWrite(raw)}catch(e:IOException){target.failWrite(raw)}
 }
 fun prune(){val files=dir?.listFiles()?.filter{it.name.matches(Regex("[0-9a-f]{64}"))} ?: return; if(files.size>20000) files.sortedBy{it.lastModified()}.take(files.size-20000).forEach{AtomicFile(it).delete()}}
}
