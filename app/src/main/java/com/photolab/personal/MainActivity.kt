package com.photolab.personal

import android.Manifest
import android.app.Activity
import android.content.ContentUris
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.MediaStore
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.photolab.personal.data.CompressOutcome
import com.photolab.personal.data.CompressPhase
import com.photolab.personal.data.AssetDisplayMeta
import com.photolab.personal.data.CategoryCache
import com.photolab.personal.data.CategoryPhoto
import com.photolab.personal.data.CollectionChangePolicy
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.DupFileCategory
import com.photolab.personal.data.ExactAnalyzer
import com.photolab.personal.data.ExactResult
import com.photolab.personal.data.FaceCacheData
import com.photolab.personal.data.FaceCluster
import com.photolab.personal.data.FaceClusterCache
import com.photolab.personal.data.FaceClusterCore
import com.photolab.personal.data.FaceGrouper
import com.photolab.personal.data.FacePhotoFaces
import com.photolab.personal.data.FaceThreshold
import com.photolab.personal.data.FileDupCore
import com.photolab.personal.data.FileDupGroup
import com.photolab.personal.data.FileDupScanner
import com.photolab.personal.data.FileDupScope
import com.photolab.personal.data.FileScanProgress
import com.photolab.personal.data.FileScanResult
import com.photolab.personal.data.IndexProgress
import com.photolab.personal.data.MetaLookup
import com.photolab.personal.data.PhotoCategory
import com.photolab.personal.data.PhotoCategoryRules
import com.photolab.personal.data.PhotoClassifier
import com.photolab.personal.data.PhotoIndexer
import com.photolab.personal.data.ReviewGroup
import com.photolab.personal.data.ReviewSnapshot
import com.photolab.personal.data.ReviewStore
import com.photolab.personal.data.QualityAnalyzer
import com.photolab.personal.data.QualityItem
import com.photolab.personal.data.SnapshotBackup
import com.photolab.personal.data.StorageItem
import com.photolab.personal.data.StorageStatsCore
import com.photolab.personal.data.StorageStatsLoader
import com.photolab.personal.data.TrashPolicy
import com.photolab.personal.data.TrashQueueState
import com.photolab.personal.data.VideoAnalyzer
import com.photolab.personal.data.VideoCompressor
import com.photolab.personal.data.VideoCompressPreset
import com.photolab.personal.data.VideoMeta
import com.photolab.personal.data.VideoResult
import com.photolab.personal.data.VisualAnalyzer
import com.photolab.personal.data.VisualResult
import com.photolab.personal.data.toDisplayMeta
import com.photolab.personal.ui.BannerTone
import com.photolab.personal.ui.BrandHeader
import com.photolab.personal.ui.CategoryScreen
import com.photolab.personal.ui.FaceGroupScreen
import com.photolab.personal.ui.FileDupScreen
import com.photolab.personal.ui.HomeScreen
import com.photolab.personal.ui.PhotoLabTheme
import com.photolab.personal.ui.QualityScreen
import com.photolab.personal.ui.ResultsScreen
import com.photolab.personal.ui.SettingsScreen
import com.photolab.personal.ui.StorageReportScreen
import com.photolab.personal.ui.VideoCompressScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class ScanStage { IDLE, INDEXING, HASHING, PREPARING_VISUAL, VISUAL, VIDEO, DONE, CANCELLED, FAILED }

// Tool screens opened from the home tab (full-screen subscreens above the 3-tab layout).
enum class ToolScreen { FILE_DUP, STORAGE, QUALITY, CATEGORY, VIDEO_COMPRESS, FACE_GROUP }

class MainActivity : ComponentActivity() {
    private var scope by mutableStateOf(PhotoScope.DENIED)
    private var videoGranted by mutableStateOf(false)
    private var progress by mutableStateOf(IndexProgress())
    private var running by mutableStateOf(false)
    private var message by mutableStateOf("")
    private var job: Job? = null
    private var exact by mutableStateOf<ExactResult?>(null)
    private var visual by mutableStateOf<VisualResult?>(null)
    private var video by mutableStateOf<VideoResult?>(null)
    private val reviews by lazy { ReviewStore(applicationContext) }
    private var groups by mutableStateOf<List<ReviewGroup>>(emptyList())
    private var meta by mutableStateOf<Map<String, AssetDisplayMeta>>(emptyMap())
    private var archived by mutableStateOf(false)
    private var restored by mutableStateOf(false)
    private var listNotice by mutableStateOf<String?>(null)
    private var videoNotice by mutableStateOf<String?>(null)
    private var stage by mutableStateOf(ScanStage.IDLE)
    private var stepDone by mutableStateOf(0)
    private var stepTotal by mutableStateOf(0)
    private var tab by mutableStateOf(0)
    private var resultType by mutableStateOf("A")
    private var backupMessage by mutableStateOf<String?>(null)
    private var backupOk by mutableStateOf(true)
    private var trashMessage by mutableStateOf<String?>(null)
    private var trashTone by mutableStateOf(BannerTone.INFO)
    private var pendingTrash: List<String>? = null
    private var queueState by mutableStateOf<TrashQueueState?>(null)

    // ---- DEV13 tool state ----
    private var tool by mutableStateOf<ToolScreen?>(null)

    // 1) Regular-file duplicates (DEV15: all-files access Download / internal storage + SAF folder option)
    private var fileScanning by mutableStateOf(false)
    private var fileScanned by mutableStateOf(0)
    private var fileHashDone by mutableStateOf(0)
    private var fileHashTotal by mutableStateOf(0)
    private var fileGroups by mutableStateOf<List<FileDupGroup>>(emptyList())
    private var fileKeep by mutableStateOf<Map<String, String>>(emptyMap())
    private var fileChecked by mutableStateOf<Set<String>>(emptySet())
    private var fileScannedOnce by mutableStateOf(false)
    private var fileNotice by mutableStateOf<String?>(null)
    private var fileNoticeTone by mutableStateOf(BannerTone.INFO)
    private var fileJob: Job? = null
    private var fileAllAccess by mutableStateOf(false)
    private var fileScope by mutableStateOf(FileDupScope.DOWNLOAD)

    // 2) Storage report (monthly chart + TOP 50)
    private var storageItems by mutableStateOf<List<StorageItem>>(emptyList())
    private var storageLoading by mutableStateOf(false)
    private var storageLoaded by mutableStateOf(false)
    private var storageSelected by mutableStateOf<Set<String>>(emptySet())
    private var storageNotice by mutableStateOf<String?>(null)
    private var storageNoticeTone by mutableStateOf(BannerTone.INFO)

    // 3) B-cut (blurry / dark) + old screenshots
    private var qualityItems by mutableStateOf<List<QualityItem>>(emptyList())
    private var qualityRunning by mutableStateOf(false)
    private var qualityDone by mutableStateOf(0)
    private var qualityTotal by mutableStateOf(0)
    private var qualityAnalyzed by mutableStateOf(false)
    private var qualitySelected by mutableStateOf<Set<String>>(emptySet())
    private var qualityNotice by mutableStateOf<String?>(null)
    private var qualityJob: Job? = null

    // 4) DEV14 on-device AI photo classification (ML Kit bundled models, offline)
    private var categoryRunning by mutableStateOf(false)
    private var categoryDone by mutableStateOf(0)
    private var categoryTotal by mutableStateOf(0)
    private var categoryPhotos by mutableStateOf<List<CategoryPhoto>>(emptyList())
    private var categoryAnalyzed by mutableStateOf(false)
    private var categoryCounts by mutableStateOf<Map<PhotoCategory, Int>>(emptyMap())
    private var categorySelected by mutableStateOf<Set<String>>(emptySet())
    private var categoryNotice by mutableStateOf<String?>(null)
    private var categoryJob: Job? = null

    // 5) DEV16 offline video compression (Media3 Transformer → new file under Movies/PhotoLabCompressed/)
    private var vcItem by mutableStateOf<StorageItem?>(null)
    private var vcMeta by mutableStateOf<VideoMeta?>(null)
    private var vcMetaLoading by mutableStateOf(false)
    private var vcPreset by mutableStateOf(VideoCompressPreset.BALANCED_1080P)
    private var vcPhase by mutableStateOf(CompressPhase.IDLE)
    private var vcProgress by mutableStateOf(0)
    private var vcOutcome by mutableStateOf<CompressOutcome?>(null)
    private var vcError by mutableStateOf<String?>(null)
    private var vcOriginalTrashed by mutableStateOf(false)
    private var vcJob: Job? = null

    // 6) DEV17 on-device face grouping (ML Kit face detection + bundled TFLite Intel 0095 embedding)
    private var faceRunning by mutableStateOf(false)
    private var faceDone by mutableStateOf(0)
    private var faceTotal by mutableStateOf(0)
    private var faceCount by mutableStateOf(0)
    private var facePhotos by mutableStateOf<List<FacePhotoFaces>>(emptyList())
    private var faceGroups by mutableStateOf<List<FaceCluster>>(emptyList())
    private var faceLabels by mutableStateOf<Map<String, String>>(emptyMap())
    private var faceThreshold by mutableStateOf(FaceThreshold.DEFAULT)
    private var faceAnalyzed by mutableStateOf(false)
    private var faceSelected by mutableStateOf<Set<String>>(emptySet())
    private var faceNotice by mutableStateOf<String?>(null)
    private var faceJob: Job? = null

    // Shared OS trash queue for the storage report / B-cut screens (MediaStore.createTrashRequest)
    private var toolPendingTrash: List<String>? = null
    private var toolQueue by mutableStateOf<TrashQueueState?>(null)
    private var toolTrashKind by mutableStateOf<ToolScreen?>(null)
    private var toolTrashMessage by mutableStateOf<String?>(null)
    private var toolTrashTone by mutableStateOf(BannerTone.INFO)

    private val request = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument(SnapshotBackup.MIME_TYPE)) { uri ->
        if (uri != null) writeBackup(uri)
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readBackup(uri)
    }

    // SAF folder picker for regular-file duplicate search (no storage permission needed).
    private val openTree = registerForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri != null) {
            runCatching {
                contentResolver.takePersistableUriPermission(
                    uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
                )
            }
            startFileScan(uri)
        }
    }

    // OS confirmation dialog for the tool screens (storage TOP 50 / B-cut). Same auto-continuing queue as results.
    private val toolTrashRequest = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pending = toolPendingTrash
        toolPendingTrash = null
        val queue = toolQueue
        if (pending == null || queue == null) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            applyToolTrashed(pending)
            val next = TrashPolicy.nextBatch(queue)
            if (next.pendingIds.isEmpty()) {
                toolQueue = null
                toolTrashTone = BannerTone.SUCCESS
                toolTrashMessage = "${TrashPolicy.completeNotice(next.completedIds.size)} · ${TrashPolicy.RECOVER_HINT}"
            } else {
                toolQueue = next
                toolTrashTone = BannerTone.INFO
                toolTrashMessage = "${TrashPolicy.progressNotice(next)} · ${TrashPolicy.RECOVER_HINT}"
                launchToolTrashBatch(next)
            }
        } else {
            val completed = queue.completedIds.size
            val remaining = (queue.total - completed).coerceAtLeast(0)
            toolQueue = null
            toolTrashTone = BannerTone.INFO
            toolTrashMessage = TrashPolicy.cancelNotice(completed, remaining)
        }
    }

    // OS confirmation dialog for MediaStore.createTrashRequest: only RESULT_OK changes our list.
    // DEV12 auto-continuation: after an approved batch, the next batch's OS dialog opens automatically
    // until every queued item is moved; a cancel stops the whole queue and reports what completed.
    private val trashRequest = registerForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val pending = pendingTrash
        pendingTrash = null
        val queue = queueState
        if (pending == null || queue == null) return@registerForActivityResult
        if (result.resultCode == Activity.RESULT_OK) {
            applyTrashed(pending)
            val next = TrashPolicy.nextBatch(queue)
            if (next.pendingIds.isEmpty()) {
                queueState = null
                trashTone = BannerTone.SUCCESS
                trashMessage = "${TrashPolicy.completeNotice(next.completedIds.size)} · ${TrashPolicy.RECOVER_HINT}"
            } else {
                queueState = next
                trashTone = BannerTone.INFO
                trashMessage = "${TrashPolicy.progressNotice(next)} · ${TrashPolicy.RECOVER_HINT}"
                launchTrashBatch(next)
            }
        } else {
            val completed = queue.completedIds.size
            val remaining = (queue.total - completed).coerceAtLeast(0)
            queueState = null
            trashTone = BannerTone.INFO
            trashMessage = TrashPolicy.cancelNotice(completed, remaining)
        }
    }

    private fun currentScope() = PermissionPolicy.resolve(
        Build.VERSION.SDK_INT,
        granted(Manifest.permission.READ_EXTERNAL_STORAGE),
        granted(Manifest.permission.READ_MEDIA_IMAGES),
        granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    )

    private fun videoAllowed() = PermissionPolicy.videoResolve(
        Build.VERSION.SDK_INT,
        granted(Manifest.permission.READ_EXTERNAL_STORAGE),
        granted(Manifest.permission.READ_MEDIA_VIDEO)
    )

    private fun startScan() {
        if (running || scope == PhotoScope.DENIED) return
        val initial = scope
        groups = emptyList(); meta = emptyMap(); archived = false; restored = false
        running = true; progress = IndexProgress(); message = ""; exact = null; visual = null; video = null; listNotice = null
        trashMessage = null; backupMessage = null; videoNotice = null
        stage = ScanStage.INDEXING; stepDone = 0; stepTotal = 0
        job = lifecycleScope.launch {
            try {
                val indexChanged = PhotoIndexer(applicationContext).scan(initial == PhotoScope.FULL, { currentScope() == initial }) { value ->
                    withContext(Dispatchers.Main) { progress = value }
                }
                stage = ScanStage.HASHING; stepDone = 0; stepTotal = 0
                val exactResult = ExactAnalyzer(applicationContext).analyze({ currentScope() == initial }) { done, total ->
                    withContext(Dispatchers.Main) { stepDone = done; stepTotal = total }
                }
                exact = exactResult
                stage = ScanStage.PREPARING_VISUAL; stepDone = 0; stepTotal = 0
                val visualResult = VisualAnalyzer(applicationContext).analyze(exactResult, { currentScope() == initial }) { done, total ->
                    withContext(Dispatchers.Main) { stage = ScanStage.VISUAL; stepDone = done; stepTotal = total }
                }
                visual = visualResult
                // DEV12: optional video duplicate scan. Video permission is independent from photos: a denied
                // permission simply skips this stage and never fails the photo results.
                var videoResult: VideoResult? = null
                if (videoAllowed()) {
                    stage = ScanStage.VIDEO; stepDone = 0; stepTotal = 0
                    val result = VideoAnalyzer(applicationContext).analyze({ videoAllowed() }) { done, total ->
                        withContext(Dispatchers.Main) { stage = ScanStage.VIDEO; stepDone = done; stepTotal = total }
                    }
                    videoResult = result
                    if (result.permissionDenied) {
                        videoNotice = "동영상 접근 권한이 변경되어 동영상 중복 분석을 건너뛰었습니다"
                    }
                }
                video = videoResult
                val newGroups = exactResult.groups.map { g ->
                    ReviewGroup("A", g.members.map { it.id }, g.keep.id, g.members.associate { it.id to it.bytes }, g.members.associate { it.id to it.revision })
                } + visualResult.groups.map { g ->
                    ReviewGroup(g.type, g.members.map { it.id }, g.keep.id, g.members.associate { it.id to it.bytes }, g.members.associate { it.id to it.revision })
                } + videoResult?.groups.orEmpty().map { g ->
                    ReviewGroup("V", g.members.map { it.id }, g.keep.id, g.members.associate { it.id to it.bytes }, g.members.associate { it.id to it.revision })
                }
                groups = newGroups
                listNotice = CollectionChangePolicy.notice(indexChanged, exactResult.listChanged, visualResult.listChanged || videoResult?.listChanged == true)
                if (currentScope() != initial) throw SecurityException("권한 변경")
                val displayMeta = HashMap<String, AssetDisplayMeta>()
                val photoIds = newGroups.filter { it.type != "V" }.flatMap { it.ids }.toSet()
                if (photoIds.isNotEmpty()) {
                    val resolved = withContext(Dispatchers.IO) {
                        runCatching { MetaLookup(applicationContext).resolve(photoIds) }
                            .getOrDefault(emptyMap<String, AssetDisplayMeta>())
                    }
                    displayMeta.putAll(resolved)
                }
                videoResult?.groups?.forEach { g ->
                    g.members.forEach { member -> displayMeta[member.id] = member.toDisplayMeta() }
                }
                meta = displayMeta
                if (SessionPolicy.canPersistResults(initial)) {
                    withContext(Dispatchers.IO) { runCatching { reviews.save(newGroups, displayMeta) } }
                }
                stage = ScanStage.DONE
            } catch (e: CancellationException) {
                groups = emptyList(); meta = emptyMap(); video = null; stage = ScanStage.CANCELLED; message = "분석 중단"; throw e
            } catch (e: Exception) {
                groups = emptyList(); meta = emptyMap(); video = null; stage = ScanStage.FAILED; message = FailureMessage.describe(e)
            } finally {
                running = false
            }
        }
    }

    private fun granted(p: String) = checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED

    private fun refresh() {
        val next = currentScope()
        val scopeChanged = SessionPolicy.invalidatesRunning(scope, next)
        if (scopeChanged) {
            job?.cancel()
            qualityJob?.cancel()
            qualityRunning = false
            categoryJob?.cancel()
            categoryRunning = false
            faceJob?.cancel()
            faceRunning = false
            faceAnalyzed = false
            facePhotos = emptyList()
            faceGroups = emptyList()
            faceSelected = emptySet()
            faceLabels = emptyMap()
            faceCount = 0
            faceDone = 0
            faceTotal = 0
            progress = IndexProgress()
            exact = null
            visual = null
            video = null
            stepDone = 0
            stepTotal = 0
            if (running) {
                stage = ScanStage.CANCELLED
                message = "분석 중단"
            }
            // Tool data mirrors the current permission scope, so drop cached rows when the scope changes.
            storageLoaded = false
            storageItems = emptyList()
            storageSelected = emptySet()
            qualityAnalyzed = false
            qualityItems = emptyList()
            qualitySelected = emptySet()
            categoryAnalyzed = false
            categoryPhotos = emptyList()
            categorySelected = emptySet()
            categoryCounts = emptyMap()
            vcJob?.cancel()
            vcItem = null
            vcMeta = null
            resetVideoCompressState()
        }
        scope = next
        val nextVideo = videoAllowed()
        val videoChanged = nextVideo != videoGranted
        if (videoChanged) {
            // DEV16: video permission changed → drop the cached storage report so videos are re-read.
            storageLoaded = false
            storageItems = emptyList()
            storageSelected = emptySet()
        }
        videoGranted = nextVideo
        // Coming back from a permission dialog while a storage-based tool is open → reload right away.
        if ((scopeChanged || videoChanged) && (tool == ToolScreen.STORAGE || tool == ToolScreen.VIDEO_COMPRESS)) {
            loadStorage(force = true)
        }
        if (SessionPolicy.clearsVisibleResults(next)) {
            groups = emptyList()
            meta = emptyMap()
            archived = false
            restored = false
            trashMessage = null
            backupMessage = null
            videoNotice = null
            pendingTrash = null
            queueState = null
        }
    }

    private fun ask() {
        request.launch(
            when {
                Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
                Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
                else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
            }
        )
    }

    // Separate request so a video denial never touches photo permissions.
    private fun askVideo() {
        if (Build.VERSION.SDK_INT >= 33) request.launch(arrayOf(Manifest.permission.READ_MEDIA_VIDEO))
        else ask()
    }

    override fun onResume() {
        super.onResume()
        refresh()
        // DEV15: come back from the all-files access settings screen → refresh the grant state immediately.
        val grantedAllFiles = FileDupScanner(applicationContext).hasAllFilesAccess()
        if (fileAllAccess != grantedAllFiles) fileAllAccess = grantedAllFiles
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        refresh()
        if (SessionPolicy.canPersistResults(scope)) {
            lifecycleScope.launch {
                val loaded: Pair<List<ReviewGroup>, Map<String, AssetDisplayMeta>> = withContext(Dispatchers.IO) {
                    runCatching { reviews.load() to reviews.loadMeta() }
                        .getOrElse { emptyList<ReviewGroup>() to emptyMap<String, AssetDisplayMeta>() }
                }
                val savedGroups = loaded.first
                if (!running && scope == PhotoScope.FULL && groups.isEmpty() && savedGroups.isNotEmpty()) {
                    groups = savedGroups
                    archived = true
                    restored = false
                    val storedMeta = loaded.second
                    val missing = savedGroups.flatMap { it.ids }.toSet() - storedMeta.keys
                    val resolved = if (missing.isNotEmpty()) {
                        withContext(Dispatchers.IO) {
                            runCatching { MetaLookup(applicationContext).resolve(missing) }
                                .getOrDefault(emptyMap<String, AssetDisplayMeta>())
                        }
                    } else emptyMap()
                    meta = storedMeta + resolved
                }
            }
        }
        setContent {
            PhotoLabTheme {
                val scheme = MaterialTheme.colorScheme
                Scaffold(
                    containerColor = scheme.background,
                    bottomBar = {
                        NavigationBar(containerColor = scheme.surface, tonalElevation = 0.dp) {
                            val items = listOf(
                                Triple("홈", Icons.Rounded.Home, 0),
                                Triple("결과", Icons.Rounded.List, 1),
                                Triple("설정", Icons.Rounded.Settings, 2)
                            )
                            items.forEach { (label, icon, index) ->
                                NavigationBarItem(
                                    selected = tab == index,
                                    onClick = { tool = null; tab = index },
                                    icon = { Icon(icon, contentDescription = label) },
                                    label = { Text(label, fontWeight = if (tab == index) FontWeight.Bold else FontWeight.Medium) },
                                    colors = NavigationBarItemDefaults.colors(
                                        selectedIconColor = scheme.primary,
                                        selectedTextColor = scheme.primary,
                                        indicatorColor = scheme.primaryContainer,
                                        unselectedIconColor = scheme.onSurfaceVariant,
                                        unselectedTextColor = scheme.onSurfaceVariant
                                    )
                                )
                            }
                        }
                    }
                ) { padding ->
                    Column(Modifier.fillMaxSize().padding(padding)) {
                        BrandHeader(AppInfo.VERSION_NAME)
                        Box(Modifier.weight(1f).fillMaxSize()) {
                            val currentTool = tool
                            if (currentTool != null) {
                                when (currentTool) {
                                    ToolScreen.FILE_DUP -> FileDupScreen(
                                        hasAllAccess = fileAllAccess,
                                        scope = fileScope,
                                        scanning = fileScanning,
                                        scannedFiles = fileScanned,
                                        hashDone = fileHashDone,
                                        hashTotal = fileHashTotal,
                                        groups = fileGroups,
                                        keepMap = fileKeep,
                                        checked = fileChecked,
                                        scannedOnce = fileScannedOnce,
                                        notice = fileNotice,
                                        noticeTone = fileNoticeTone,
                                        onBack = { if (!fileScanning) tool = null },
                                        onOpenAllFilesAccess = {
                                            FileDupScanner(applicationContext).openAllFilesAccessSettings()
                                        },
                                        onPickFolder = { openTree.launch(null) },
                                        onSelectScope = { next -> if (!fileScanning) fileScope = next },
                                        onStartScan = { startFileRootScan(fileScope) },
                                        onCancelScan = { fileJob?.cancel() },
                                        onSetKeep = { group, uri -> setFileKeep(group, uri) },
                                        onToggleCheck = { group, uri -> toggleFileCheck(group, uri) },
                                        onSelectAllNonKeep = { uris -> selectFileNonKeep(uris) },
                                        onClearSelection = { if (!fileScanning) fileChecked = emptySet() },
                                        onDeleteConfirmed = { uris -> deleteConfirmedFiles(uris) }
                                    )
                                    ToolScreen.STORAGE -> StorageReportScreen(
                                        loading = storageLoading,
                                        items = storageItems,
                                        selected = storageSelected,
                                        notice = storageNotice,
                                        noticeTone = storageNoticeTone,
                                        trashMessage = if (toolTrashKind == ToolScreen.STORAGE) toolTrashMessage else null,
                                        trashTone = toolTrashTone,
                                        onBack = { tool = null },
                                        onReload = { loadStorage(force = true) },
                                        onToggle = { key -> toggleStorageSelected(key) },
                                        onSelectAll = { keys -> selectStorageAll(keys) },
                                        onClearSelection = { storageSelected = emptySet() },
                                        onTrash = { keys -> requestToolTrash(ToolScreen.STORAGE, keys) },
                                        onCompressVideo = { key -> openVideoCompressTarget(key) },
                                        onOpenVideoCompress = { openVideoCompressList() }
                                    )
                                    ToolScreen.QUALITY -> QualityScreen(
                                        hasPhotoAccess = scope != PhotoScope.DENIED,
                                        running = qualityRunning,
                                        done = qualityDone,
                                        total = qualityTotal,
                                        photos = qualityItems,
                                        analyzed = qualityAnalyzed,
                                        selected = qualitySelected,
                                        notice = qualityNotice,
                                        trashMessage = if (toolTrashKind == ToolScreen.QUALITY) toolTrashMessage else null,
                                        trashTone = toolTrashTone,
                                        onBack = { if (!qualityRunning) tool = null },
                                        onRequestPermission = { ask() },
                                        onStart = { startQualityAnalysis() },
                                        onCancel = { qualityJob?.cancel() },
                                        onToggle = { key -> toggleQualitySelected(key) },
                                        onSelectAll = { keys -> selectQualityAll(keys) },
                                        onClearSelection = { qualitySelected = emptySet() },
                                        onTrash = { keys -> requestToolTrash(ToolScreen.QUALITY, keys) }
                                    )
                                    ToolScreen.CATEGORY -> CategoryScreen(
                                        hasPhotoAccess = scope != PhotoScope.DENIED,
                                        running = categoryRunning,
                                        done = categoryDone,
                                        total = categoryTotal,
                                        photos = categoryPhotos,
                                        analyzed = categoryAnalyzed,
                                        liveCounts = categoryCounts,
                                        selected = categorySelected,
                                        notice = categoryNotice,
                                        trashMessage = if (toolTrashKind == ToolScreen.CATEGORY) toolTrashMessage else null,
                                        trashTone = toolTrashTone,
                                        onBack = { if (!categoryRunning) tool = null },
                                        onRequestPermission = { ask() },
                                        onStart = { startCategoryAnalysis() },
                                        onCancel = { categoryJob?.cancel() },
                                        onToggle = { id -> toggleCategorySelected(id) },
                                        onSelectAll = { ids -> selectCategoryAll(ids) },
                                        onClearSelection = { categorySelected = emptySet() },
                                        onTrash = { ids -> requestToolTrash(ToolScreen.CATEGORY, ids) }
                                    )
                                    ToolScreen.VIDEO_COMPRESS -> VideoCompressScreen(
                                        loading = storageLoading,
                                        videoGranted = videoGranted,
                                        videos = remember(storageItems) { storageItems.filter { it.isVideo }.sortedByDescending { it.bytes }.take(StorageStatsCore.TOP_LIMIT) },
                                        selected = vcItem,
                                        meta = vcMeta,
                                        metaLoading = vcMetaLoading,
                                        preset = vcPreset,
                                        phase = vcPhase,
                                        progress = vcProgress,
                                        outcome = vcOutcome,
                                        errorMessage = vcError,
                                        originalTrashed = vcOriginalTrashed,
                                        trashMessage = if (toolTrashKind == ToolScreen.VIDEO_COMPRESS) toolTrashMessage else null,
                                        trashTone = toolTrashTone,
                                        notice = storageNotice,
                                        noticeTone = storageNoticeTone,
                                        onBack = { if (vcPhase != CompressPhase.RUNNING) tool = null },
                                        onPickAnother = { if (vcPhase != CompressPhase.RUNNING) clearVideoCompressTarget() },
                                        onRequestVideoPermission = { askVideo() },
                                        onSelectVideo = { item -> selectVideoCompressTarget(item) },
                                        onSelectPreset = { option -> if (vcPhase != CompressPhase.RUNNING && vcPhase != CompressPhase.DONE) vcPreset = option },
                                        onStart = { startVideoCompress() },
                                        onCancel = { vcJob?.cancel() },
                                        onTrashOriginal = { vcItem?.let { requestToolTrash(ToolScreen.VIDEO_COMPRESS, listOf(it.key)) } }
                                    )
                                    ToolScreen.FACE_GROUP -> FaceGroupScreen(
                                        hasPhotoAccess = scope != PhotoScope.DENIED,
                                        running = faceRunning,
                                        done = faceDone,
                                        total = faceTotal,
                                        faceCount = faceCount,
                                        groups = faceGroups,
                                        labels = faceLabels,
                                        threshold = faceThreshold,
                                        analyzed = faceAnalyzed,
                                        selected = faceSelected,
                                        notice = faceNotice,
                                        trashMessage = if (toolTrashKind == ToolScreen.FACE_GROUP) toolTrashMessage else null,
                                        trashTone = toolTrashTone,
                                        onBack = { if (!faceRunning) tool = null },
                                        onRequestPermission = { ask() },
                                        onStart = { startFaceGrouping() },
                                        onCancel = { faceJob?.cancel() },
                                        onSelectThreshold = { option -> selectFaceThreshold(option) },
                                        onRename = { cluster, name -> renameFaceCluster(cluster, name) },
                                        onToggle = { id -> toggleFaceSelected(id) },
                                        onSelectAll = { ids -> selectFaceAll(ids) },
                                        onClearSelection = { faceSelected = emptySet() },
                                        onTrash = { ids -> requestToolTrash(ToolScreen.FACE_GROUP, ids.map { "i:$it" }) }
                                    )
                                }
                            } else when (tab) {
                                0 -> HomeScreen(
                                    scope = scope,
                                    running = running,
                                    stage = stage,
                                    progress = progress,
                                    stepDone = stepDone,
                                    stepTotal = stepTotal,
                                    groups = groups,
                                    message = message,
                                    listNotice = listNotice,
                                    archived = archived,
                                    restored = restored,
                                    videoGranted = videoGranted,
                                    videoNotice = videoNotice,
                                    onRequestPermission = { ask() },
                                    onRequestVideoPermission = { askVideo() },
                                    onStartScan = { startScan() },
                                    onCancel = { job?.cancel() },
                                    onOpenResults = { type ->
                                        resultType = type
                                        tab = 1
                                    },
                                    onOpenFileDup = { openTool(ToolScreen.FILE_DUP) },
                                    onOpenStorage = { openTool(ToolScreen.STORAGE) },
                                    onOpenQuality = { openTool(ToolScreen.QUALITY) },
                                    onOpenCategory = { openTool(ToolScreen.CATEGORY) },
                                    onOpenVideoCompress = { openVideoCompressList() },
                                    onOpenFaceGroup = { openFaceGroup() }
                                )
                                1 -> ResultsScreen(
                                    scope = scope,
                                    selectedType = resultType,
                                    onSelectType = { resultType = it },
                                    groups = groups,
                                    meta = meta,
                                    archived = archived,
                                    restored = restored,
                                    listNotice = listNotice,
                                    preview = SessionPolicy.canPreview(scope, archived),
                                    persist = SessionPolicy.canPersistSelection(scope, archived),
                                    store = reviews,
                                    running = running,
                                    sdkInt = Build.VERSION.SDK_INT,
                                    trashMessage = trashMessage,
                                    trashTone = trashTone,
                                    onStartScan = { startScan() },
                                    onTrash = { ids -> requestTrash(ids) },
                                    onToggleTrash = { group, id -> toggleTrash(group, id) }
                                )
                                else -> SettingsScreen(
                                    scope = scope,
                                    running = running,
                                    groups = groups,
                                    progress = progress,
                                    exactErrors = exact?.errors ?: 0,
                                    visualErrors = visual?.errors ?: 0,
                                    truncated = visual?.truncated == true,
                                    backupMessage = backupMessage,
                                    backupOk = backupOk,
                                    trashMessage = trashMessage,
                                    trashTone = trashTone,
                                    videoGranted = videoGranted,
                                    videoErrors = video?.errors ?: 0,
                                    onRequestPermission = { ask() },
                                    onRequestVideoPermission = { askVideo() },
                                    onOpenSystemSettings = {
                                        startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:$packageName")))
                                    },
                                    onExport = { startExport() },
                                    onImport = { openBackup.launch(arrayOf("*/*")) },
                                    onClear = { clearRecords() }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    // ---- Similar photo (C) explicit trash checkboxes ----

    private fun toggleTrash(group: ReviewGroup, id: String) {
        val toggled = TrashPolicy.toggleTrash(group, id)
        if (toggled === group) return
        val updated = groups.map { if (it.key == group.key) toggled else it }
        if (updated == groups) return
        groups = updated
        val persistNow = SessionPolicy.canPersistResults(scope) && SessionPolicy.canPersistSelection(scope, archived)
        if (persistNow) {
            val snapshotGroups = updated
            val snapshotMeta = meta
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { runCatching { reviews.save(snapshotGroups, snapshotMeta) } }
            }
        }
    }

    // ---- Safe trash move (MediaStore.createTrashRequest, user-approved, restorable) ----

    private fun assetUri(assetId: String, video: Boolean = isVideoId(assetId)): Uri? {
        val volume = assetId.substringBeforeLast(':', "")
        val mediaId = assetId.substringAfterLast(':', "").toLongOrNull() ?: return null
        if (volume.isEmpty() || mediaId <= 0L) return null
        val collection = if (video) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
        return runCatching { ContentUris.withAppendedId(collection, mediaId) }.getOrNull()
    }

    private fun isVideoId(assetId: String): Boolean = groups.any { it.type == "V" && assetId in it.ids }

    private fun requestTrash(ids: List<String>) {
        if (queueState != null) return
        val unique = ids.distinct()
        if (unique.isEmpty()) return
        val locked = TrashPolicy.lockedReason(Build.VERSION.SDK_INT, scope == PhotoScope.FULL, archived, running)
        if (locked != null) {
            trashTone = BannerTone.WARNING
            trashMessage = locked
            return
        }
        if (Build.VERSION.SDK_INT < 30) {
            trashTone = BannerTone.WARNING
            trashMessage = TrashPolicy.LOCKED_API_MESSAGE
            return
        }
        val valid = unique.filter { assetUri(it) != null }
        if (valid.isEmpty()) {
            trashTone = BannerTone.ERROR
            trashMessage = "휴지통으로 보낼 사진을 찾을 수 없습니다"
            return
        }
        val queue = TrashPolicy.startQueue(valid) ?: return
        queueState = queue
        launchTrashBatch(queue)
    }

    private fun launchTrashBatch(queue: TrashQueueState) {
        if (Build.VERSION.SDK_INT < 30) {
            pendingTrash = null
            queueState = null
            trashTone = BannerTone.WARNING
            trashMessage = TrashPolicy.LOCKED_API_MESSAGE
            return
        }
        val validIds = ArrayList<String>(queue.activeIds.size)
        val uris = ArrayList<Uri>(queue.activeIds.size)
        for (id in queue.activeIds) {
            val uri = assetUri(id) ?: continue
            validIds.add(id)
            uris.add(uri)
        }
        if (uris.isEmpty()) {
            pendingTrash = null
            queueState = null
            trashTone = BannerTone.ERROR
            trashMessage = "휴지통으로 보낼 항목을 찾을 수 없습니다"
            return
        }
        try {
            // System confirmation dialog; the OS moves files to the trash (restorable 30 days). Never a permanent delete.
            val pendingIntent = MediaStore.createTrashRequest(contentResolver, uris, true)
            pendingTrash = validIds
            trashRequest.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
        } catch (e: Exception) {
            pendingTrash = null
            queueState = null
            trashTone = BannerTone.ERROR
            trashMessage = "휴지통 요청을 시작할 수 없습니다: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun applyTrashed(ids: List<String>) {
        val updated = TrashPolicy.applyTrash(groups, ids)
        val remainingIds = updated.flatMap { it.ids }.toSet()
        groups = updated
        meta = meta.filterKeys { it in remainingIds }
        if (updated.isEmpty()) {
            archived = false
            restored = false
        }
        val persistNow = SessionPolicy.canPersistResults(scope) && SessionPolicy.canPersistSelection(scope, archived)
        if (persistNow) {
            val snapshotGroups = updated
            val snapshotMeta = meta
            lifecycleScope.launch {
                withContext(Dispatchers.IO) { runCatching { reviews.save(snapshotGroups, snapshotMeta) } }
            }
        }
    }

    // ---- DEV13 tool screens: file duplicates (SAF), storage report, B-cut ----

    private fun openTool(target: ToolScreen) {
        tool = target
        if (toolQueue == null) {
            toolTrashMessage = null
            toolTrashKind = null
        }
        when (target) {
            ToolScreen.STORAGE -> {
                storageNotice = null
                loadStorage(force = false)
            }
            ToolScreen.QUALITY -> qualityNotice = null
            ToolScreen.FILE_DUP -> {}
            ToolScreen.CATEGORY -> {
                categoryNotice = null
                loadCategoryCache()
            }
            ToolScreen.VIDEO_COMPRESS -> {
                storageNotice = null
                loadStorage(force = false)
            }
            ToolScreen.FACE_GROUP -> {
                faceNotice = null
                loadFaceCache()
            }
        }
    }

    // 1) Regular-file duplicate search: DEV15 all-files access (Download / internal storage) or SAF folder.
    // Read-only until the user confirms deletion through the two warning dialogs.

    private fun startFileRootScan(scope: FileDupScope) {
        if (fileScanning) return
        val scanner = FileDupScanner(applicationContext)
        if (!scanner.hasAllFilesAccess()) {
            fileAllAccess = false
            fileNoticeTone = BannerTone.WARNING
            fileNotice = "모든 파일 접근 권한을 허용하면 Download·내장 메모리를 바로 검사할 수 있습니다"
            return
        }
        fileScope = scope
        runFileScan("파일") { onProgress -> scanner.scanScope(scope, { scanner.hasAllFilesAccess() }, onProgress) }
    }

    private fun startFileScan(treeUri: Uri) {
        val scanner = FileDupScanner(applicationContext)
        fileScope = FileDupScope.SAF
        runFileScan("폴더") { onProgress -> scanner.scan(treeUri, { true }, onProgress) }
    }

    private fun runFileScan(
        what: String,
        scan: suspend (onProgress: suspend (FileScanProgress) -> Unit) -> FileScanResult
    ) {
        fileJob?.cancel()
        fileScanning = true
        fileScannedOnce = false
        fileGroups = emptyList(); fileKeep = emptyMap(); fileChecked = emptySet()
        fileScanned = 0; fileHashDone = 0; fileHashTotal = 0
        fileNotice = null; fileNoticeTone = BannerTone.INFO
        fileJob = lifecycleScope.launch {
            try {
                val result = scan { p ->
                    withContext(Dispatchers.Main) {
                        fileScanned = p.files
                        if (p.hashTotal > 0) {
                            fileHashDone = p.hashed
                            fileHashTotal = p.hashTotal
                        }
                    }
                }
                fileGroups = result.groups
                fileKeep = result.groups.associate { it.key to it.keep.uri }
                fileScannedOnce = true
                val extras = ArrayList<String>()
                if (result.errors > 0) extras.add("읽기 실패 ${result.errors}개")
                if (result.truncated) extras.add("일부 폴더 생략")
                if (result.groups.isEmpty()) {
                    fileNoticeTone = BannerTone.INFO
                    fileNotice = "중복 파일을 찾지 못했습니다 · 파일 ${DisplayFormat.countLabel(result.entries.size)}개 확인" +
                        if (extras.isNotEmpty()) " · ${extras.joinToString(" · ")}" else ""
                } else if (extras.isNotEmpty()) {
                    fileNoticeTone = BannerTone.WARNING
                    fileNotice = extras.joinToString(" · ")
                }
            } catch (e: CancellationException) {
                fileNoticeTone = BannerTone.INFO
                fileNotice = "${what} 탐색을 중단했습니다"
                throw e
            } catch (e: SecurityException) {
                fileAllAccess = FileDupScanner(applicationContext).hasAllFilesAccess()
                fileNoticeTone = BannerTone.WARNING
                fileNotice = "모든 파일 접근 권한이 변경되어 탐색을 중단했습니다"
            } catch (e: Exception) {
                fileNoticeTone = BannerTone.ERROR
                fileNotice = "${what}을 읽을 수 없습니다: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                fileScanning = false
            }
        }
    }

    private fun setFileKeep(group: FileDupGroup, uri: String) {
        if (group.members.none { it.uri == uri }) return
        fileKeep = fileKeep + (group.key to uri)
        // The kept file can never be a delete target.
        if (uri in fileChecked) fileChecked = fileChecked - uri
    }

    private fun toggleFileCheck(group: FileDupGroup, uri: String) {
        if (uri == FileDupCore.keepUri(group, fileKeep)) return
        if (group.members.none { it.uri == uri }) return
        fileChecked = if (uri in fileChecked) fileChecked - uri else fileChecked + uri
    }

    // DEV16: one-tap "보존 유지 · 나머지 전체 선택". The requested URIs are intersected with the pure
    // selectAllNonKeep set of every group, so a kept file (or a stale/non-member URI) can never be checked.
    private fun selectFileNonKeep(uris: List<String>) {
        if (fileScanning) return
        val keepOf: (FileDupGroup) -> String = { FileDupCore.keepUri(it, fileKeep) }
        val allowed = FileDupCore.selectAllNonKeep(fileGroups, DupFileCategory.ALL, keepOf)
        val safe = uris.filter { it in allowed }
        if (safe.isNotEmpty()) fileChecked = (fileChecked + safe).toSet()
    }

    // Called only after the two warning dialogs in FileDupScreen. Deletes only the confirmed, checked, non-kept URIs.
    private fun deleteConfirmedFiles(uris: List<String>) {
        if (uris.isEmpty() || fileScanning) return
        val keepOf: (FileDupGroup) -> String = { FileDupCore.keepUri(it, fileKeep) }
        // Shared guard for file:// (all-files) and content:// (SAF): checked only, never the kept file.
        val targets = FileDupCore.confirmedTargets(fileGroups, keepOf, fileChecked, uris)
        if (targets.isEmpty()) return
        lifecycleScope.launch {
            val scanner = FileDupScanner(applicationContext)
            val deleted = ArrayList<String>()
            var failed = 0
            for (entry in targets) {
                val parsed = runCatching { Uri.parse(entry.uri) }.getOrNull()
                if (parsed != null && scanner.delete(parsed)) deleted.add(entry.uri) else failed++
            }
            if (deleted.isNotEmpty()) {
                fileGroups = FileDupCore.applyDeleted(fileGroups, deleted)
                fileChecked = fileChecked - deleted.toSet()
                fileKeep = fileGroups.associate { g ->
                    g.key to (fileKeep[g.key]?.takeIf { k -> g.members.any { it.uri == k } } ?: g.keep.uri)
                }
            }
            fileNoticeTone = when {
                deleted.isEmpty() -> BannerTone.ERROR
                failed > 0 -> BannerTone.WARNING
                else -> BannerTone.SUCCESS
            }
            fileNotice = when {
                deleted.isEmpty() -> "삭제하지 못했습니다 · 파일이 이미 없거나 읽기 전용입니다"
                failed > 0 -> "${deleted.size}개 삭제 완료 · ${failed}개 실패"
                else -> "${deleted.size}개 파일을 삭제했습니다 · 휴지통을 거치지 않아 복구할 수 없습니다"
            }
        }
    }

    // 2) Storage report: monthly chart + largest 50 (images + videos when video permission is granted)

    private fun loadStorage(force: Boolean) {
        if (storageLoading) return
        if (storageLoaded && !force) return
        val videoOnly = tool == ToolScreen.VIDEO_COMPRESS && videoGranted
        if (scope == PhotoScope.DENIED && !videoOnly) {
            storageNoticeTone = BannerTone.WARNING
            storageNotice = "사진 접근 권한을 허용하면 용량 리포트를 볼 수 있습니다"
            storageItems = emptyList()
            return
        }
        storageLoading = true
        storageNotice = null
        lifecycleScope.launch {
            try {
                val items = StorageStatsLoader(applicationContext).load(videoAllowed())
                storageItems = items
                storageSelected = emptySet()
                storageLoaded = true
                if (scope == PhotoScope.PARTIAL) {
                    storageNoticeTone = BannerTone.INFO
                    storageNotice = "선택한 사진만 집계됩니다 · 전체 사진은 모든 사진 접근 권한이 필요합니다"
                } else if (scope == PhotoScope.DENIED) {
                    storageNoticeTone = BannerTone.INFO
                    storageNotice = "동영상만 집계됩니다 · 사진은 사진 접근 권한이 필요합니다"
                } else if (videoGranted) {
                    storageNoticeTone = BannerTone.INFO
                    storageNotice = "동영상 접근 권한이 허용되어 사진과 동영상을 함께 집계했습니다"
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                storageNoticeTone = BannerTone.ERROR
                storageNotice = "용량을 불러오지 못했습니다: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                storageLoading = false
            }
        }
    }

    private fun toggleStorageSelected(key: String) {
        storageSelected = if (key in storageSelected) storageSelected - key else storageSelected + key
    }

    // DEV16: select every key of the current visible list (TOP 50), merging with existing checks.
    private fun selectStorageAll(keys: List<String>) {
        val valid = storageItems.map { it.key }.toSet()
        val add = keys.filter { it in valid }
        if (add.isNotEmpty()) storageSelected = (storageSelected + add).toSet()
    }

    // 3) B-cut analysis: sharpness/brightness heuristic + old screenshots (no ML model)

    private fun startQualityAnalysis() {
        if (qualityRunning) return
        if (scope == PhotoScope.DENIED) {
            qualityNotice = "사진 접근 권한을 허용하면 B컷 분석을 시작할 수 있습니다"
            return
        }
        val initial = scope
        qualityRunning = true; qualityDone = 0; qualityTotal = 0
        qualityItems = emptyList(); qualitySelected = emptySet()
        qualityNotice = null; qualityAnalyzed = false
        qualityJob = lifecycleScope.launch {
            try {
                val result = QualityAnalyzer(applicationContext).analyze({ currentScope() == initial }) { done, total ->
                    withContext(Dispatchers.Main) {
                        qualityDone = done
                        qualityTotal = total
                    }
                }
                qualityItems = result
                qualityAnalyzed = true
            } catch (e: CancellationException) {
                qualityNotice = "B컷 분석을 중단했습니다"
                throw e
            } catch (e: Exception) {
                qualityNotice = "B컷 분석 실패: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                qualityRunning = false
            }
        }
    }

    private fun toggleQualitySelected(key: String) {
        qualitySelected = if (key in qualitySelected) qualitySelected - key else qualitySelected + key
    }

    // DEV16: select every candidate of the current filter list (merges with other filters' checks).
    private fun selectQualityAll(keys: List<String>) {
        val valid = qualityItems.map { it.key }.toSet()
        val add = keys.filter { it in valid }
        if (add.isNotEmpty()) qualitySelected = (qualitySelected + add).toSet()
    }

    // 4) DEV14 on-device AI photo classification (bundled ML Kit models, fully offline)

    // Shows the last full-library result instantly when a cache exists (no ML Kit re-run).
    private fun loadCategoryCache() {
        if (categoryRunning || categoryAnalyzed || categoryPhotos.isNotEmpty()) return
        if (scope != PhotoScope.FULL) return
        lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) {
                runCatching { CategoryCache.load(applicationContext) }.getOrNull()
            }
            if (!categoryRunning && !categoryAnalyzed && categoryPhotos.isEmpty() && !cached.isNullOrEmpty()) {
                categoryPhotos = cached
                categoryCounts = PhotoCategoryRules.countMap(cached)
                categoryAnalyzed = true
            }
        }
    }

    private fun startCategoryAnalysis() {
        if (categoryRunning) return
        if (scope == PhotoScope.DENIED) {
            categoryNotice = "사진 접근 권한을 허용하면 AI 분류를 시작할 수 있습니다"
            return
        }
        val initial = scope
        categoryRunning = true; categoryDone = 0; categoryTotal = 0
        categoryPhotos = emptyList(); categorySelected = emptySet(); categoryCounts = emptyMap()
        categoryNotice = null; categoryAnalyzed = false
        categoryJob = lifecycleScope.launch {
            // Collected on the IO thread so a cancelled run still knows what was classified so far.
            val partial = java.util.Collections.synchronizedList(ArrayList<CategoryPhoto>())
            try {
                val result = PhotoClassifier(applicationContext).analyze(
                    checkScope = { currentScope() == initial },
                    onProgress = { done, total, counts ->
                        withContext(Dispatchers.Main) {
                            categoryDone = done
                            categoryTotal = total
                            categoryCounts = counts
                        }
                    },
                    onPhoto = { photo -> partial.add(photo) }
                )
                categoryPhotos = result
                categoryCounts = PhotoCategoryRules.countMap(result)
                categoryAnalyzed = result.isNotEmpty()
                categorySelected = emptySet()
                if (result.isEmpty()) {
                    categoryNotice = "분류할 사진이 없습니다"
                } else if (initial == PhotoScope.FULL) {
                    withContext(Dispatchers.IO) { runCatching { CategoryCache.save(applicationContext, result) } }
                }
            } catch (e: CancellationException) {
                val kept = synchronized(partial) { partial.toList() }
                if (kept.isNotEmpty()) {
                    categoryPhotos = kept
                    categoryCounts = PhotoCategoryRules.countMap(kept)
                    categoryAnalyzed = true
                    categoryNotice = "분류를 중단했습니다 · ${DisplayFormat.countLabel(kept.size)}장까지 분류됨"
                    if (initial == PhotoScope.FULL) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { CategoryCache.save(applicationContext, kept) }
                        }
                    }
                } else {
                    categoryNotice = "분류를 중단했습니다"
                }
                throw e
            } catch (e: Exception) {
                val kept = synchronized(partial) { partial.toList() }
                if (kept.isNotEmpty()) {
                    categoryPhotos = kept
                    categoryCounts = PhotoCategoryRules.countMap(kept)
                    categoryAnalyzed = true
                }
                categoryNotice = "AI 분류 실패: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                categoryRunning = false
            }
        }
    }

    private fun toggleCategorySelected(id: String) {
        if (categoryPhotos.none { it.id == id }) return
        categorySelected = if (id in categorySelected) categorySelected - id else categorySelected + id
    }

    // DEV16: select every photo of the current category filter (merges with checks from other categories).
    private fun selectCategoryAll(ids: List<String>) {
        val valid = categoryPhotos.map { it.id }.toSet()
        val add = ids.filter { it in valid }
        if (add.isNotEmpty()) categorySelected = (categorySelected + add).toSet()
    }

    // ---- DEV16 offline video compression (Media3 Transformer → new file under Movies/PhotoLabCompressed/) ----

    private fun resetVideoCompressState() {
        vcPhase = CompressPhase.IDLE
        vcProgress = 0
        vcOutcome = null
        vcError = null
        vcOriginalTrashed = false
        vcMetaLoading = false
    }

    // Opens the video compression screen on the large-video picker (home tab / storage report button).
    private fun openVideoCompressList() {
        if (vcPhase == CompressPhase.RUNNING) {
            tool = ToolScreen.VIDEO_COMPRESS
            return
        }
        vcItem = null
        vcMeta = null
        resetVideoCompressState()
        openTool(ToolScreen.VIDEO_COMPRESS)
    }

    // Opens the video compression screen directly on one large video ("압축" chip on a storage TOP row).
    private fun openVideoCompressTarget(key: String) {
        if (vcPhase == CompressPhase.RUNNING) {
            tool = ToolScreen.VIDEO_COMPRESS
            return
        }
        val item = storageItems.firstOrNull { it.key == key && it.isVideo }
        openTool(ToolScreen.VIDEO_COMPRESS)
        if (item != null) selectVideoCompressTarget(item) else clearVideoCompressTarget()
    }

    private fun selectVideoCompressTarget(item: StorageItem) {
        if (vcPhase == CompressPhase.RUNNING) return
        vcItem = item
        vcMeta = null
        resetVideoCompressState()
        if (toolQueue == null) toolTrashMessage = null
        val uri = toolKeyToUri(item.key) ?: return
        vcMetaLoading = true
        lifecycleScope.launch {
            val probed = withContext(Dispatchers.IO) { VideoCompressor(applicationContext).probe(uri) }
            if (vcItem?.key == item.key) {
                vcMeta = probed
                vcMetaLoading = false
            }
        }
    }

    private fun clearVideoCompressTarget() {
        if (vcPhase == CompressPhase.RUNNING) return
        vcItem = null
        vcMeta = null
        resetVideoCompressState()
        if (toolQueue == null) {
            toolTrashMessage = null
            toolTrashKind = null
        }
    }

    // Transcodes into a NEW file. The original video stays untouched here; moving it to the trash is the
    // separate "원본 휴지통 이동" OS request below.
    private fun startVideoCompress() {
        if (vcPhase == CompressPhase.RUNNING) return
        val item = vcItem ?: return
        val uri = toolKeyToUri(item.key)
        if (uri == null) {
            vcPhase = CompressPhase.FAILED
            vcError = "동영상을 찾을 수 없습니다"
            return
        }
        val key = item.key
        val preset = vcPreset
        vcPhase = CompressPhase.RUNNING
        vcProgress = 0
        vcOutcome = null
        vcError = null
        vcOriginalTrashed = false
        toolTrashMessage = null
        vcJob = lifecycleScope.launch {
            try {
                val result = VideoCompressor(applicationContext).compress(uri, item.name, preset) { p ->
                    if (vcItem?.key == key) vcProgress = p
                }
                if (vcItem?.key == key) {
                    vcOutcome = result
                    vcProgress = 100
                    vcPhase = CompressPhase.DONE
                    // Refresh the storage list in the background so the new compressed file shows up.
                    storageLoaded = false
                    loadStorage(force = true)
                }
            } catch (e: CancellationException) {
                if (vcItem?.key == key && vcPhase == CompressPhase.RUNNING) {
                    vcPhase = CompressPhase.CANCELLED
                    vcProgress = 0
                }
                throw e
            } catch (e: Exception) {
                if (vcItem?.key == key) {
                    vcPhase = CompressPhase.FAILED
                    vcError = VideoCompressor.describeError(e)
                }
            }
        }
    }

    // ---- DEV17 on-device face grouping (ML Kit face detection + bundled TFLite embedding) ----

    private fun openFaceGroup() {
        faceNotice = null
        faceSelected = emptySet()
        openTool(ToolScreen.FACE_GROUP)
    }

    // Shows the last cached clusters instantly when the cache exists (no re-scan needed).
    private fun loadFaceCache() {
        if (faceRunning || faceAnalyzed || facePhotos.isNotEmpty()) return
        if (scope != PhotoScope.FULL) return
        lifecycleScope.launch {
            val cached = withContext(Dispatchers.IO) { runCatching { FaceClusterCache.load(applicationContext) }.getOrNull() }
            if (!faceRunning && !faceAnalyzed && facePhotos.isEmpty() && cached != null && cached.photos.isNotEmpty()) {
                facePhotos = cached.photos
                faceLabels = cached.labels
                faceCount = cached.photos.sumOf { it.faces.size }
                faceGroups = FaceClusterCore.cluster(cached.photos, faceThreshold.value)
                faceAnalyzed = true
            }
        }
    }

    private fun startFaceGrouping() {
        if (faceRunning) return
        if (scope == PhotoScope.DENIED) {
            faceNotice = "사진 접근 권한을 허용하면 얼굴 묶기를 시작할 수 있습니다"
            return
        }
        val initial = scope
        faceRunning = true; faceDone = 0; faceTotal = 0; faceCount = 0
        facePhotos = emptyList(); faceGroups = emptyList(); faceSelected = emptySet()
        faceNotice = null; faceAnalyzed = false
        faceJob = lifecycleScope.launch {
            // Collected on the IO thread so a cancelling run still knows what was embedded so far.
            val partial = java.util.Collections.synchronizedList(ArrayList<FacePhotoFaces>())
            try {
                val result = FaceGrouper(applicationContext).analyze(
                    checkScope = { currentScope() == initial },
                    threshold = faceThreshold.value,
                    onProgress = { done, total, faces ->
                        withContext(Dispatchers.Main) {
                            faceDone = done
                            faceTotal = total
                            faceCount = faces
                        }
                    },
                    onPhoto = { entry -> partial.add(entry) }
                )
                facePhotos = result.photos
                faceLabels = result.labels
                faceGroups = result.groups
                faceCount = result.totalFaces
                faceAnalyzed = true
                faceSelected = emptySet()
                if (result.photos.isEmpty()) {
                    faceNotice = "스캔할 사진이 없습니다"
                } else if (result.totalFaces == 0) {
                    faceNotice = "사진에서 얼굴을 찾지 못했습니다"
                }
            } catch (e: CancellationException) {
                val kept = synchronized(partial) { partial.toList() }
                if (kept.isNotEmpty()) {
                    val cachedLabels = withContext(NonCancellable + Dispatchers.IO) {
                        runCatching { FaceClusterCache.load(applicationContext)?.labels }.getOrNull().orEmpty()
                    }
                    val labels = FaceClusterCore.pruneLabels(cachedLabels, kept)
                    facePhotos = kept
                    faceLabels = labels
                    faceGroups = FaceClusterCore.cluster(kept, faceThreshold.value)
                    faceCount = kept.sumOf { it.faces.size }
                    faceAnalyzed = true
                    faceNotice = "스캔을 중단했습니다 · ${DisplayFormat.countLabel(kept.size)}장까지 분석됨"
                    if (initial == PhotoScope.FULL) {
                        withContext(NonCancellable + Dispatchers.IO) {
                            runCatching { FaceGrouper.saveCache(applicationContext, kept, labels) }
                        }
                    }
                } else {
                    faceNotice = "스캔을 중단했습니다"
                }
                throw e
            } catch (e: Exception) {
                val kept = synchronized(partial) { partial.toList() }
                if (kept.isNotEmpty()) {
                    facePhotos = kept
                    faceGroups = FaceClusterCore.cluster(kept, faceThreshold.value)
                    faceCount = kept.sumOf { it.faces.size }
                    faceAnalyzed = true
                }
                faceNotice = "얼굴 스캔 실패: ${e.message ?: e.javaClass.simpleName}"
            } finally {
                faceRunning = false
            }
        }
    }

    private fun selectFaceThreshold(option: FaceThreshold) {
        if (faceRunning || option == faceThreshold) return
        faceThreshold = option
        faceSelected = emptySet()
        if (facePhotos.isNotEmpty()) faceGroups = FaceClusterCore.cluster(facePhotos, option.value)
    }

    private fun renameFaceCluster(cluster: FaceCluster, name: String) {
        val updated = FaceClusterCore.labelCluster(cluster, name, faceLabels)
        faceLabels = updated
        val photos = facePhotos
        if (scope == PhotoScope.FULL && photos.isNotEmpty()) {
            lifecycleScope.launch {
                withContext(Dispatchers.IO) {
                    runCatching { FaceGrouper.saveCache(applicationContext, photos, updated) }
                }
            }
        }
    }

    private fun toggleFaceSelected(photoId: String) {
        if (faceGroups.none { photoId in it.photoIds }) return
        faceSelected = if (photoId in faceSelected) faceSelected - photoId else faceSelected + photoId
    }

    private fun selectFaceAll(photoIds: List<String>) {
        val valid = facePhotos.map { it.photoId }.toSet()
        val add = photoIds.filter { it in valid }
        if (add.isNotEmpty()) faceSelected = (faceSelected + add).toSet()
    }

    // Shared OS trash flow for tool screens (keys are "i:volume:id" for photos, "v:volume:id" for videos)

    private fun toolKeyToUri(key: String): Uri? {
        val video = key.startsWith("v:")
        val assetId = key.removePrefix("v:").removePrefix("i:")
        return assetUri(assetId, video)
    }

    private fun requestToolTrash(kind: ToolScreen, keys: List<String>) {
        if (toolQueue != null) return
        val unique = keys.distinct()
        if (unique.isEmpty()) return
        if (Build.VERSION.SDK_INT < 30) {
            toolTrashTone = BannerTone.WARNING
            toolTrashMessage = TrashPolicy.LOCKED_API_MESSAGE
            return
        }
        val valid = unique.filter { toolKeyToUri(it) != null }
        if (valid.isEmpty()) {
            toolTrashTone = BannerTone.ERROR
            toolTrashMessage = "휴지통으로 보낼 항목을 찾을 수 없습니다"
            return
        }
        val queue = TrashPolicy.startQueue(valid) ?: return
        toolTrashKind = kind
        toolQueue = queue
        toolTrashMessage = null
        launchToolTrashBatch(queue)
    }

    private fun launchToolTrashBatch(queue: TrashQueueState) {
        if (Build.VERSION.SDK_INT < 30) {
            toolPendingTrash = null
            toolQueue = null
            toolTrashTone = BannerTone.WARNING
            toolTrashMessage = TrashPolicy.LOCKED_API_MESSAGE
            return
        }
        val validIds = ArrayList<String>(queue.activeIds.size)
        val uris = ArrayList<Uri>(queue.activeIds.size)
        for (key in queue.activeIds) {
            val uri = toolKeyToUri(key) ?: continue
            validIds.add(key)
            uris.add(uri)
        }
        if (uris.isEmpty()) {
            toolPendingTrash = null
            toolQueue = null
            toolTrashTone = BannerTone.ERROR
            toolTrashMessage = "휴지통으로 보낼 항목을 찾을 수 없습니다"
            return
        }
        try {
            // System confirmation dialog; the OS moves files to the trash (restorable 30 days). Never a permanent delete.
            val pendingIntent = MediaStore.createTrashRequest(contentResolver, uris, true)
            toolPendingTrash = validIds
            toolTrashRequest.launch(IntentSenderRequest.Builder(pendingIntent.intentSender).build())
        } catch (e: Exception) {
            toolPendingTrash = null
            toolQueue = null
            toolTrashTone = BannerTone.ERROR
            toolTrashMessage = "휴지통 요청을 시작할 수 없습니다: ${e.message ?: e.javaClass.simpleName}"
        }
    }

    private fun applyToolTrashed(keys: List<String>) {
        val removed = keys.toSet()
        when (toolTrashKind) {
            ToolScreen.STORAGE -> {
                storageItems = storageItems.filter { it.key !in removed }
                storageSelected = storageSelected - removed
            }
            ToolScreen.QUALITY -> {
                qualityItems = qualityItems.filter { it.key !in removed }
                qualitySelected = qualitySelected - removed
            }
            ToolScreen.CATEGORY -> {
                categoryPhotos = categoryPhotos.filter { it.id !in removed }
                categorySelected = categorySelected - removed
                categoryCounts = PhotoCategoryRules.countMap(categoryPhotos)
                if (scope == PhotoScope.FULL && categoryPhotos.isNotEmpty()) {
                    val snapshot = categoryPhotos
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) { runCatching { CategoryCache.save(applicationContext, snapshot) } }
                    }
                }
            }
            ToolScreen.VIDEO_COMPRESS -> {
                val originalKey = vcItem?.key
                if (originalKey != null && originalKey in removed) {
                    vcOriginalTrashed = true
                    storageItems = storageItems.filter { it.key !in removed }
                    storageSelected = storageSelected - removed
                }
            }
            ToolScreen.FACE_GROUP -> {
                val ids = keys.map { it.removePrefix("i:") }.toSet()
                val remaining = facePhotos.filter { it.photoId !in ids }
                facePhotos = remaining
                faceLabels = FaceClusterCore.pruneLabels(faceLabels, remaining)
                faceGroups = FaceClusterCore.cluster(remaining, faceThreshold.value)
                faceCount = remaining.sumOf { it.faces.size }
                faceSelected = faceSelected - ids
                if (scope == PhotoScope.FULL) {
                    val photosNow = remaining
                    val labelsNow = faceLabels
                    lifecycleScope.launch {
                        withContext(Dispatchers.IO) {
                            runCatching { FaceGrouper.saveCache(applicationContext, photosNow, labelsNow) }
                        }
                    }
                }
            }
            else -> {}
        }
    }

    // ---- Backup export / restore (SAF, no extra storage permission) ----

    private fun startExport() {
        if (groups.isEmpty() || running) return
        createBackup.launch(DisplayFormat.backupFileName(System.currentTimeMillis()))
    }

    private fun writeBackup(uri: Uri) {
        val snapshot = ReviewSnapshot(
            version = SnapshotBackup.CURRENT_VERSION,
            exportedAt = System.currentTimeMillis(),
            appVersion = AppInfo.VERSION_NAME,
            groups = groups,
            selections = reviews.selections(groups),
            meta = meta
        )
        val text = SnapshotBackup.encode(snapshot)
        lifecycleScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val out = contentResolver.openOutputStream(uri) ?: error("파일을 열 수 없습니다")
                    out.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                }
            }
            if (result.isSuccess) {
                backupOk = true
                backupMessage = "내보내기 완료: ${snapshot.groups.size}그룹 · ${snapshot.groups.sumOf { it.ids.size }}장"
            } else {
                backupOk = false
                backupMessage = "내보내기 실패: ${result.exceptionOrNull()?.message ?: "알 수 없는 오류"}"
            }
        }
    }

    private fun readBackup(uri: Uri) {
        lifecycleScope.launch {
            val raw = withContext(Dispatchers.IO) { runCatching { readTextLimited(uri) }.getOrNull() }
            if (raw == null) {
                backupOk = false
                backupMessage = "복원 실패: 백업 파일을 읽을 수 없습니다"
                return@launch
            }
            when (val decoded = SnapshotBackup.decode(raw)) {
                is SnapshotBackup.DecodeResult.Rejected -> {
                    backupOk = false
                    backupMessage = "복원 실패: ${decoded.reason}"
                }
                is SnapshotBackup.DecodeResult.Success -> {
                    val snapshot = decoded.snapshot
                    when {
                        running -> {
                            backupOk = false
                            backupMessage = "복원 실패: 분석 중에는 불러올 수 없습니다"
                        }
                        scope != PhotoScope.FULL -> {
                            backupOk = false
                            backupMessage = "복원 실패: 전체 사진 접근 권한이 필요합니다"
                        }
                        else -> {
                            groups = snapshot.groups
                            meta = snapshot.meta
                            archived = false
                            restored = true
                            stage = ScanStage.IDLE
                            message = ""
                            listNotice = null
                            videoNotice = null
                            trashMessage = null
                            withContext(Dispatchers.IO) { runCatching { reviews.restore(snapshot) } }
                            backupOk = true
                            backupMessage = "복원 완료: ${snapshot.groups.size}그룹 · ${snapshot.groups.sumOf { it.ids.size }}장"
                            resultType = firstTypeWithGroups(snapshot.groups)
                            tab = 1
                        }
                    }
                }
            }
        }
    }

    private fun firstTypeWithGroups(list: List<ReviewGroup>): String =
        list.firstOrNull { it.type == "A" }?.type
            ?: list.firstOrNull { it.type == "B" }?.type
            ?: list.firstOrNull { it.type == "C" }?.type
            ?: list.firstOrNull { it.type == "V" }?.type
            ?: list.firstOrNull()?.type
            ?: "A"

    private fun readTextLimited(uri: Uri): String? {
        val input = contentResolver.openInputStream(uri) ?: return null
        return input.use { stream ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16 * 1024)
            var total = 0
            while (true) {
                val read = stream.read(buffer)
                if (read < 0) break
                if (read == 0) continue
                total += read
                if (total > SnapshotBackup.MAX_TEXT_LENGTH) return null
                out.write(buffer, 0, read)
            }
            out.toByteArray().toString(Charsets.UTF_8)
        }
    }

    private fun clearRecords() {
        reviews.clear()
        groups = emptyList()
        meta = emptyMap()
        archived = false
        restored = false
        stage = ScanStage.IDLE
        progress = IndexProgress()
        exact = null
        visual = null
        video = null
        message = ""
        listNotice = null
        videoNotice = null
        backupMessage = null
        trashMessage = null
        pendingTrash = null
        queueState = null
        stepDone = 0
        stepTotal = 0
        FaceClusterCache.clear(applicationContext)
        faceJob?.cancel()
        faceRunning = false
        faceAnalyzed = false
        facePhotos = emptyList()
        faceGroups = emptyList()
        faceLabels = emptyMap()
        faceSelected = emptySet()
        faceCount = 0
        faceDone = 0
        faceTotal = 0
        faceNotice = null
    }
}
