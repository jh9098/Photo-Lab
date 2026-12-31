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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.lifecycleScope
import com.photolab.personal.data.AssetDisplayMeta
import com.photolab.personal.data.CollectionChangePolicy
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.ExactAnalyzer
import com.photolab.personal.data.ExactResult
import com.photolab.personal.data.IndexProgress
import com.photolab.personal.data.MetaLookup
import com.photolab.personal.data.PhotoIndexer
import com.photolab.personal.data.ReviewGroup
import com.photolab.personal.data.ReviewSnapshot
import com.photolab.personal.data.ReviewStore
import com.photolab.personal.data.SnapshotBackup
import com.photolab.personal.data.TrashPolicy
import com.photolab.personal.data.TrashQueueState
import com.photolab.personal.data.VideoAnalyzer
import com.photolab.personal.data.VideoResult
import com.photolab.personal.data.VisualAnalyzer
import com.photolab.personal.data.VisualResult
import com.photolab.personal.data.toDisplayMeta
import com.photolab.personal.ui.BannerTone
import com.photolab.personal.ui.BrandHeader
import com.photolab.personal.ui.HomeScreen
import com.photolab.personal.ui.PhotoLabTheme
import com.photolab.personal.ui.ResultsScreen
import com.photolab.personal.ui.SettingsScreen
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream

enum class ScanStage { IDLE, INDEXING, HASHING, PREPARING_VISUAL, VISUAL, VIDEO, DONE, CANCELLED, FAILED }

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

    private val request = registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { refresh() }

    private val createBackup = registerForActivityResult(ActivityResultContracts.CreateDocument(SnapshotBackup.MIME_TYPE)) { uri ->
        if (uri != null) writeBackup(uri)
    }

    private val openBackup = registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) readBackup(uri)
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
        if (SessionPolicy.invalidatesRunning(scope, next)) {
            job?.cancel()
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
        }
        scope = next
        videoGranted = videoAllowed()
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
                                    onClick = { tab = index },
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
                            when (tab) {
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
                                    }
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

    private fun assetUri(assetId: String): Uri? {
        val volume = assetId.substringBeforeLast(':', "")
        val mediaId = assetId.substringAfterLast(':', "").toLongOrNull() ?: return null
        if (volume.isEmpty() || mediaId <= 0L) return null
        val collection = if (isVideoId(assetId)) MediaStore.Video.Media.getContentUri(volume) else MediaStore.Images.Media.getContentUri(volume)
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
    }
}
