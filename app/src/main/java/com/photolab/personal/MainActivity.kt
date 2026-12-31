package com.photolab.personal

import android.Manifest
import android.graphics.Bitmap
import android.util.Size
import android.provider.MediaStore
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.*
import com.photolab.personal.data.*

class MainActivity : ComponentActivity() {
 private var scope by mutableStateOf(PhotoScope.DENIED)
 private var progress by mutableStateOf(IndexProgress())
 private var running by mutableStateOf(false)
 private var message by mutableStateOf("")
 private var job: Job? = null
 private var exact by mutableStateOf<ExactResult?>(null)
 private var visual by mutableStateOf<VisualResult?>(null)
 private val reviews by lazy { ReviewStore(applicationContext) }
 private var groups by mutableStateOf<List<ReviewGroup>>(emptyList())
 private var archived by mutableStateOf(false)
 private var exactStatus by mutableStateOf("")
 private var listNotice by mutableStateOf<String?>(null)
 private fun currentScope() = PermissionPolicy.resolve(Build.VERSION.SDK_INT, granted(Manifest.permission.READ_EXTERNAL_STORAGE), granted(Manifest.permission.READ_MEDIA_IMAGES), granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED))
 private fun startScan() {
  if(running || scope == PhotoScope.DENIED) return
  val initial = scope
  groups = emptyList(); archived = false; running = true; progress = IndexProgress(); message = ""; exact = null; visual = null; exactStatus = ""; listNotice = null
  job = lifecycleScope.launch {
   try {
    val indexChanged = PhotoIndexer(applicationContext).scan(initial == PhotoScope.FULL, { currentScope() == initial }) { value -> withContext(Dispatchers.Main) { progress = value } }
    exactStatus = "완전 중복 분석 중"
    val exactResult = ExactAnalyzer(applicationContext).analyze({ currentScope() == initial }) { done,total -> withContext(Dispatchers.Main) { exactStatus = "해시 검사 $done / $total" } }
    exact = exactResult
    exactStatus = "유사 분석 준비 중"
    val visualResult = VisualAnalyzer(applicationContext).analyze(exactResult, { currentScope() == initial }) { done,total -> withContext(Dispatchers.Main) { exactStatus = "유사 분석 $done / $total" } }
    visual = visualResult
    groups = exactResult.groups.map { g -> ReviewGroup("A",g.members.map{it.id},g.keep.id,g.members.associate{it.id to it.bytes},g.members.associate{it.id to it.revision}) } + visualResult.groups.map { g -> ReviewGroup(g.type,g.members.map{it.id},g.keep.id,g.members.associate{it.id to it.bytes},g.members.associate{it.id to it.revision}) }
    listNotice = CollectionChangePolicy.notice(indexChanged, exactResult.listChanged, visualResult.listChanged)
    if(currentScope()!=initial) throw SecurityException("권한 변경")
    if(SessionPolicy.canPersistResults(initial)) withContext(Dispatchers.IO){reviews.save(groups)}
    exactStatus = "분석 완료"
   }
   catch(e: CancellationException) { groups=emptyList(); message = "분석 중단"; throw e }
   catch(e: Exception) { groups=emptyList(); message = FailureMessage.describe(e) }
   finally { running = false }
  }
 }
 private val request = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }
 private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
 private fun refresh() { val next = currentScope(); if(SessionPolicy.invalidatesRunning(scope, next)) { job?.cancel(); progress = IndexProgress(); exact = null; visual = null; exactStatus = "" }; scope = next; if(SessionPolicy.clearsVisibleResults(next)) { groups = emptyList(); archived = false } }
 private fun ask() { request.launch(when { Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED); Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES); else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE) }) }
 override fun onResume() { super.onResume(); refresh() }
 override fun onCreate(savedInstanceState: Bundle?) {
  super.onCreate(savedInstanceState); refresh(); if(SessionPolicy.canPersistResults(scope)) lifecycleScope.launch { val saved=withContext(Dispatchers.IO){reviews.load()}; if(!running && scope==PhotoScope.FULL && groups.isEmpty()){groups=saved;archived=saved.isNotEmpty()} }
  setContent { MaterialTheme(colorScheme = darkColorScheme(primary = Color(0xFFA7C7F5), background = Color(0xFF101B2B), surface = Color(0xFF1C2C40))) {
   var tab by remember { mutableIntStateOf(0) }
   Scaffold(bottomBar = { NavigationBar { listOf("홈", "결과", "설정").forEachIndexed { i, label -> NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Text(listOf("⌂", "▦", "⚙")[i]) }, label = { Text(label) }) } } }) { padding ->
    Column(Modifier.padding(padding).padding(20.dp).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
     Text("PHOTO LAB", style = MaterialTheme.typography.headlineMedium)
     Text("DEV10 · 읽기 전용 분석")
     when(tab) {
      0 -> { Card { Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
       Text(when(scope) { PhotoScope.FULL -> "전체 사진 접근 허용"; PhotoScope.PARTIAL -> "선택한 사진만 접근 가능"; PhotoScope.DENIED -> "사진 접근 권한 필요" })
       Text("사진은 외부로 전송하거나 수정하지 않습니다.")
       if(scope != PhotoScope.FULL) Button(onClick = { ask() }) { Text("사진 접근 권한 요청") }
       if(scope != PhotoScope.DENIED) {
        Text(if(progress.complete) "수집 완료: ${progress.scanned}장" else "수집 중/대기: ${progress.scanned}장")
        Text("헤더 확인 ${progress.valid}장 · 오류 ${progress.errors}장 · 재사용 ${progress.reused}장")
        if(running) { LinearProgressIndicator(); OutlinedButton(onClick = { job?.cancel() }) { Text("중단") } }
        else Button(onClick = { startScan() }) { Text("사진 목록 분석") }
        Text(exactStatus); Text(message); listNotice?.let { Text(it) }; if(archived) Text("이전 분석 기록 · 최신 상태 확인은 재분석 필요"); listOf("A" to "완전 중복", "B" to "변형 중복", "C" to "유사 사진").forEach { (type,label) -> val rows=groups.filter{it.type==type}; Text("$label: ${rows.size}그룹 / ${rows.sumOf{it.ids.size}}장") }
       }
      } } }
      1 -> { var type by remember { mutableStateOf("A") }; Row { listOf("A" to "완전 중복", "B" to "변형", "C" to "유사").forEach{(t,label)-> TextButton(onClick={type=t}){Text(label)} } }; if(archived) Text("이전 분석 기록 · 재분석 후 사진 비교 가능"); listNotice?.let { Text(it) }; val rows=groups.filter{it.type==type}; Text("${rows.size}그룹 · 삭제하지 않음"); if(rows.isEmpty()) Text("분석 결과 없음"); LazyColumn(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)){items(rows.size,key={rows[it].key}){i-> ReviewCard(rows[i],reviews,SessionPolicy.canPreview(scope,archived),SessionPolicy.canPersistSelection(scope,archived))}} }
      2 -> { Text("권한 상태: ${scope.name}"); OutlinedButton(onClick = { startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName"))) }) { Text("시스템 권한 설정") }; Text("버전 0.1.0-dev10"); Text("분석 오류: 헤더 ${progress.errors} / 해시 ${exact?.errors ?: 0} / 시각 ${visual?.errors ?: 0}"); if(visual?.truncated==true) Text("후보 한도 초과: 결과 불완전"); OutlinedButton(enabled=!running,onClick={reviews.clear();groups=emptyList();archived=false}){Text("저장된 검토 기록 초기화")} }
     }
    }
   }
  } }
 }
}

@Composable private fun ReviewCard(group:ReviewGroup,store:ReviewStore,preview:Boolean,persist:Boolean){
 var keep by remember(group.key){mutableStateOf(if(persist && preview)store.selected(group) else group.recommended)}
 var zoom by remember(group.key){mutableStateOf<String?>(null)}
 Card { Column(Modifier.padding(12.dp),verticalArrangement=Arrangement.spacedBy(8.dp)){
 Text("${group.ids.size}장 · 후보 ${group.bytes.filterKeys{it!=keep}.values.sum()/1024} KB")
 group.ids.forEach{id->Row(horizontalArrangement=Arrangement.spacedBy(8.dp)){
 if(preview) PhotoPreview(id,128,Modifier.size(76.dp).clickable{zoom=id})
 RadioButton(enabled=preview,selected=keep==id,onClick={keep=id;if(persist)store.select(group,id)})
 Column(Modifier.weight(1f)){Text(if(id==keep)"보존 선택" else "검토 후보");Text(id,style=MaterialTheme.typography.bodySmall);if(id==group.recommended)Text("자동 추천")}
 }}
 }}
 if(preview && zoom!=null) AlertDialog(onDismissRequest={zoom=null},confirmButton={TextButton(onClick={zoom=null}){Text("닫기")}},text={PhotoPreview(requireNotNull(zoom),1024,Modifier.fillMaxWidth().height(320.dp))})
}
@Composable private fun PhotoPreview(id:String,size:Int,modifier:Modifier){
 val context=LocalContext.current
 var bitmap by remember(id,size){mutableStateOf<Bitmap?>(null)}
 LaunchedEffect(id,size){bitmap=withContext(Dispatchers.IO){runCatching{val volume=id.substringBeforeLast(':');val mediaId=id.substringAfterLast(':').toLong();val uri=android.content.ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume),mediaId);context.contentResolver.loadThumbnail(uri,Size(size,size),null)}.getOrNull()}}
 val image=bitmap
 if(image!=null) Image(image.asImageBitmap(),contentDescription="사진 미리보기",modifier=modifier) else Box(modifier){Text("미리보기 없음",style=MaterialTheme.typography.bodySmall)}
}
