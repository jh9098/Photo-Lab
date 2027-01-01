package com.photolab.personal.ui

import android.content.ContentUris
import android.graphics.Bitmap
import android.provider.MediaStore
import android.util.Size
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.FaceCluster
import com.photolab.personal.data.FaceClusterCore
import com.photolab.personal.data.FaceEmbedding
import com.photolab.personal.data.FaceThreshold
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

// DEV17: on-device face grouping screen (ML Kit face detection + bundled TFLite Intel 0095 embedding).
// Empty hero -> scan progress (N / M장 · 얼굴 K개) + cancel -> circular avatar grid of people
// ("이름 없음 1", "이름 없음 2"... or the saved name) -> person detail with rename dialog, 3-column
// photo grid, lightbox and multi-select trash (MediaStore.createTrashRequest, restorable 30 days).
@Composable
fun FaceGroupScreen(
    hasPhotoAccess: Boolean,
    running: Boolean,
    done: Int,
    total: Int,
    faceCount: Int,
    groups: List<FaceCluster>,
    labels: Map<String, String>,
    threshold: FaceThreshold,
    analyzed: Boolean,
    selected: Set<String>,
    notice: String?,
    trashMessage: String?,
    trashTone: BannerTone,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onSelectThreshold: (FaceThreshold) -> Unit,
    onRename: (FaceCluster, String) -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onTrash: (List<String>) -> Unit
) {
    var detailId by remember { mutableStateOf<Int?>(null) }
    var lightboxId by remember { mutableStateOf<String?>(null) }
    var renameTarget by remember { mutableStateOf<FaceCluster?>(null) }

    LaunchedEffect(running, analyzed) {
        if (running || !analyzed) {
            detailId = null
            lightboxId = null
            renameTarget = null
        }
    }
    // Re-clustering (threshold change / re-scan / trash) can renumber clusters: leave a missing detail.
    LaunchedEffect(groups) {
        if (detailId != null && groups.none { it.id == detailId }) {
            detailId = null
            lightboxId = null
        }
    }

    val names = remember(groups, labels) { FaceClusterCore.displayNames(groups, labels) }
    val detail = detailId?.let { id -> groups.firstOrNull { it.id == id } }
    val photoTotal = remember(groups) { groups.flatMap { it.photoIds }.distinct().size }

    LaunchedEffect(detail, lightboxId) {
        if (lightboxId != null && detail != null && lightboxId !in detail.photoIds) lightboxId = null
    }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            FaceGroupHeader(
                subtitle = when {
                    running -> "온디바이스 얼굴 인식 · 인터넷 0"
                    detail != null -> "${names[detail.id] ?: FaceClusterCore.unnamedLabel(1)} · 사진 ${DisplayFormat.countLabel(detail.photoCount)}장"
                    analyzed -> "${groups.size}명 · 얼굴 ${DisplayFormat.countLabel(faceCount)}개 · 사진 ${DisplayFormat.countLabel(photoTotal)}장"
                    else -> "온디바이스 얼굴 인식 · 같은 사람끼리 모으고 이름 붙이기"
                },
                onBack = {
                    when {
                        running -> Unit
                        detail != null -> {
                            detailId = null
                            lightboxId = null
                            onClearSelection()
                        }
                        else -> onBack()
                    }
                }
            )
            if (notice != null || trashMessage != null) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (notice != null) NoticeBanner(notice, BannerTone.INFO)
                    if (trashMessage != null) NoticeBanner(trashMessage, trashTone)
                }
            }
            when {
                running -> FaceRunningProgress(done = done, total = total, faceCount = faceCount, onCancel = onCancel)
                !analyzed -> FaceEmptyHero(
                    hasPhotoAccess = hasPhotoAccess,
                    onStart = onStart,
                    onRequestPermission = onRequestPermission
                )
                detail != null -> FaceDetailView(
                    cluster = detail,
                    displayName = names[detail.id] ?: FaceClusterCore.unnamedLabel(detail.id),
                    selected = selected,
                    onOpenPhoto = { id -> lightboxId = id },
                    onToggle = onToggle,
                    onRequestRename = { renameTarget = detail }
                )
                else -> FaceOverview(
                    groups = groups,
                    names = names,
                    threshold = threshold,
                    onOpen = { cluster ->
                        onClearSelection()
                        detailId = cluster.id
                    },
                    onSelectThreshold = onSelectThreshold,
                    onStart = onStart
                )
            }
        }
        AnimatedVisibility(
            visible = analyzed && !running && detail != null,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            val cluster = detail
            if (cluster != null) {
                FaceSelectionBar(
                    selectedCount = selected.size,
                    clusterPhotos = cluster.photoIds,
                    onSelectAll = { onSelectAll(cluster.photoIds) },
                    onClear = onClearSelection,
                    onTrash = { onTrash(selected.toList()) }
                )
            }
        }
    }

    val rename = renameTarget
    if (rename != null) {
        FaceRenameDialog(
            cluster = rename,
            labels = labels,
            onDismiss = { renameTarget = null },
            onConfirm = { name ->
                onRename(rename, name)
                renameTarget = null
            }
        )
    }

    val boxPhoto = lightboxId
    if (boxPhoto != null) {
        FaceLightbox(
            photoId = boxPhoto,
            selected = boxPhoto in selected,
            onToggleSelect = { onToggle(boxPhoto) },
            onDismiss = { lightboxId = null }
        )
    }
}

@Composable
private fun FaceGroupHeader(subtitle: String, onBack: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().padding(start = 6.dp, end = 20.dp, top = 2.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(
                Icons.AutoMirrored.Rounded.ArrowBack,
                contentDescription = "뒤로",
                tint = scheme.onSurface
            )
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = "인물 묶기",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Black,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Surface(
                    shape = RoundedCornerShape(50),
                    color = scheme.secondaryContainer,
                    modifier = Modifier.widthIn(max = 206.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 7.dp, end = 9.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(3.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = scheme.onSecondaryContainer,
                            modifier = Modifier.size(11.dp)
                        )
                        Text(
                            text = "오프라인 온디바이스 · 인터넷 0",
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSecondaryContainer,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---- Empty state ----

@Composable
private fun ColumnScope.FaceEmptyHero(
    hasPhotoAccess: Boolean,
    onStart: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(title = "같은 사람끼리 자동으로 모아 주세요") {
            Text(
                text = "사진에서 얼굴을 찾아 비슷한 얼굴끼리 묶고, 인물마다 이름(하은, 엄마, 아빠…)을 붙여 정리할 수 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            FaceStepRow("1", "얼굴 검출 · ML Kit Face Detection (기기 내 번들 모델)")
            FaceStepRow("2", "얼굴 임베딩 · Intel MobileNet 256차원 (기기 내 TFLite)")
            FaceStepRow("3", "묶기 · 코사인 유사도 Greedy Centroid (기본 ${FaceThreshold.DEFAULT.value})")
            Surface(shape = RoundedCornerShape(14.dp), color = scheme.secondaryContainer) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = scheme.onSecondaryContainer,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "모든 분석은 기기 안에서만 실행됩니다 · 사진·얼굴 정보를 외부로 보내지 않습니다(인터넷 권한 없음) · 스캔은 읽기 전용입니다",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = scheme.onSecondaryContainer
                    )
                }
            }
            if (!hasPhotoAccess) {
                Button(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("사진 접근 권한 허용", fontWeight = FontWeight.Bold)
                }
            }
            Button(
                onClick = onStart,
                enabled = hasPhotoAccess,
                modifier = Modifier.fillMaxWidth().height(50.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("얼굴 스캔 시작", fontWeight = FontWeight.Bold)
            }
            Text(
                text = "처음 한 번은 사진 수에 따라 수 분이 걸릴 수 있고, 다음부터는 바뀐 사진만 다시 분석합니다.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun FaceStepRow(index: String, text: String) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            modifier = Modifier.size(20.dp).clip(CircleShape).background(scheme.primaryContainer),
            contentAlignment = Alignment.Center
        ) {
            Text(index, style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold, color = scheme.onPrimaryContainer)
        }
        Text(text, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
    }
}

// ---- Running state ----

@Composable
private fun ColumnScope.FaceRunningProgress(done: Int, total: Int, faceCount: Int, onCancel: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(title = "얼굴 스캔 중") {
            LinearProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50))
            )
            Text(
                text = "${DisplayFormat.countLabel(done)} / ${DisplayFormat.countLabel(total)}장 · 얼굴 ${DisplayFormat.countLabel(faceCount)}개",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold
            )
            Text(
                text = "얼굴을 찾고 임베딩을 계산하는 중입니다. 화면을 나가도 스캔은 계속되며, 중단해도 지금까지 찾은 인물은 남습니다.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("스캔 취소", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

// ---- Overview: circular avatar grid of people ----

@Composable
private fun ColumnScope.FaceOverview(
    groups: List<FaceCluster>,
    names: Map<Int, String>,
    threshold: FaceThreshold,
    onOpen: (FaceCluster) -> Unit,
    onSelectThreshold: (FaceThreshold) -> Unit,
    onStart: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    if (groups.isEmpty()) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionCard(title = "찾은 얼굴이 없습니다") {
                Text(
                    text = "사진에서 얼굴을 찾지 못했습니다. 얼굴이 작게 나온 사진이 많다면 다시 스캔해 보세요.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth().height(48.dp), shape = RoundedCornerShape(16.dp)) {
                    Text("다시 스캔", fontWeight = FontWeight.Bold)
                }
            }
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.padding(bottom = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "인물 ${groups.size}명",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedButton(
                        onClick = onStart,
                        shape = RoundedCornerShape(50),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("다시 스캔", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    }
                }
                Text(
                    text = "묶음 정확도 · ${threshold.label} (${threshold.value})",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FaceThreshold.values().forEach { option ->
                        FaceThresholdChip(
                            option = option,
                            active = option == threshold,
                            onClick = { onSelectThreshold(option) }
                        )
                    }
                }
                Text(
                    text = threshold.description,
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
                Text(
                    text = "인물을 탭하면 이름을 붙이고 사진을 볼 수 있습니다",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
        items(items = groups, key = { it.id }) { cluster ->
            val rep = cluster.representative
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(18.dp))
                    .clickable { onOpen(cluster) }
                    .padding(vertical = 8.dp, horizontal = 4.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                FaceAvatar(
                    photoId = rep.photoId,
                    embedding = rep.embedding,
                    modifier = Modifier.size(84.dp)
                )
                Text(
                    text = names[cluster.id] ?: FaceClusterCore.unnamedLabel(cluster.id),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "사진 ${DisplayFormat.countLabel(cluster.photoCount)}장",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}

@Composable
private fun FaceThresholdChip(option: FaceThreshold, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) scheme.primary else scheme.surfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClick() }
    ) {
        Text(
            text = "${option.label} ${option.value}",
            style = MaterialTheme.typography.labelMedium,
            fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
            color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
            maxLines = 1,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

// ---- Person detail: header card + 3-column photo grid ----

@Composable
private fun ColumnScope.FaceDetailView(
    cluster: FaceCluster,
    displayName: String,
    selected: Set<String>,
    onOpenPhoto: (String) -> Unit,
    onToggle: (String) -> Unit,
    onRequestRename: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val rep = cluster.representative
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        FaceAvatar(photoId = rep.photoId, embedding = rep.embedding, modifier = Modifier.size(56.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(
                text = displayName,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Black,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "사진 ${DisplayFormat.countLabel(cluster.photoCount)}장 · 얼굴 ${DisplayFormat.countLabel(cluster.faceCount)}개",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        OutlinedButton(
            onClick = onRequestRename,
            shape = RoundedCornerShape(50),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
        ) {
            Icon(Icons.Rounded.Edit, contentDescription = null, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(4.dp))
            Text("이름 수정", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
        }
    }
    val photos = cluster.photoIds
    if (photos.isEmpty()) {
        Box(Modifier.fillMaxWidth().weight(1f).padding(24.dp), contentAlignment = Alignment.Center) {
            Text("이 인물의 사진이 없습니다", style = MaterialTheme.typography.bodySmall, color = scheme.onSurfaceVariant)
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 6.dp, bottom = 176.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(items = photos, key = { it }) { photoId ->
            FacePhotoCell(
                photoId = photoId,
                selected = photoId in selected,
                onOpen = { onOpenPhoto(photoId) },
                onToggle = { onToggle(photoId) }
            )
        }
    }
}

@Composable
private fun FacePhotoCell(photoId: String, selected: Boolean, onOpen: () -> Unit, onToggle: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val scale by animateFloatAsState(targetValue = if (selected) 0.93f else 1f, label = "facePhotoCellScale")
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(1f)
            .graphicsLayer {
                scaleX = scale
                scaleY = scale
            }
            .clip(RoundedCornerShape(14.dp))
            .clickable { onOpen() }
    ) {
        PhotoPreview(
            id = photoId,
            sizePx = 320,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        if (selected) {
            Box(Modifier.fillMaxSize().background(scheme.primary.copy(alpha = 0.20f)))
            Box(Modifier.fillMaxSize().border(3.dp, scheme.primary, RoundedCornerShape(14.dp)))
        }
        Box(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(5.dp)
                .size(28.dp)
                .clip(CircleShape)
                .background(if (selected) scheme.primary else Color.Black.copy(alpha = 0.36f))
                .clickable { onToggle() },
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Add,
                contentDescription = if (selected) "선택 해제" else "휴지통 선택",
                tint = Color.White,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

@Composable
private fun FaceSelectionBar(
    selectedCount: Int,
    clusterPhotos: List<String>,
    onSelectAll: () -> Unit,
    onClear: () -> Unit,
    onTrash: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
        shape = RoundedCornerShape(22.dp),
        color = scheme.surface,
        shadowElevation = 12.dp,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "선택한 ${DisplayFormat.countLabel(selectedCount)}장",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "이 인물의 사진 ${DisplayFormat.countLabel(clusterPhotos.size)}장",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onSelectAll,
                    enabled = clusterPhotos.isNotEmpty(),
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "전체 선택 (${DisplayFormat.countLabel(clusterPhotos.size)})",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onClear,
                    enabled = selectedCount > 0,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text("선택 해제", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
                }
            }
            Button(
                onClick = onTrash,
                enabled = selectedCount > 0,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = scheme.tertiary,
                    contentColor = scheme.onTertiary,
                    disabledContainerColor = scheme.surfaceVariant,
                    disabledContentColor = scheme.onSurfaceVariant
                ),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text(
                    text = if (selectedCount > 0) "선택한 ${DisplayFormat.countLabel(selectedCount)}장 휴지통 이동" else "정리할 사진을 체크하세요",
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                text = "OS 확인창을 거쳐 휴지통으로 이동 · 30일 내 복구할 수 있습니다",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

// ---- Rename dialog ----

@Composable
private fun FaceRenameDialog(
    cluster: FaceCluster,
    labels: Map<String, String>,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val existing = FaceClusterCore.nameForCluster(cluster, labels).orEmpty()
    var input by remember(cluster) { mutableStateOf(existing) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("인물 이름", fontWeight = FontWeight.Bold) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = input,
                    onValueChange = { value -> input = value.take(MAX_NAME_LENGTH) },
                    label = { Text("이름") },
                    placeholder = { Text("예: 하은, 엄마, 아빠") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Text(
                    text = "저장하면 이 인물의 모든 사진에 이름이 표시됩니다. 비워 두면 '이름 없음'으로 돌아갑니다.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(input) }) { Text("저장", fontWeight = FontWeight.Bold) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("취소") }
        }
    )
}

// ---- Lightbox ----

@Composable
private fun FaceLightbox(
    photoId: String,
    selected: Boolean,
    onToggleSelect: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Dialog(
        onDismissRequest = onDismiss,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp).fillMaxHeight(0.88f),
            shape = RoundedCornerShape(26.dp),
            color = scheme.surface
        ) {
            Column(Modifier.fillMaxSize()) {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 8.dp, top = 8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "사진 미리보기",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onDismiss) {
                        Icon(Icons.Rounded.Close, contentDescription = "닫기")
                    }
                }
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(horizontal = 14.dp)
                        .clip(RoundedCornerShape(20.dp))
                        .background(scheme.surfaceVariant)
                ) {
                    PhotoPreview(
                        id = photoId,
                        sizePx = 1080,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Button(
                        onClick = onToggleSelect,
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (selected) scheme.primary else scheme.tertiary,
                            contentColor = if (selected) scheme.onPrimary else scheme.onTertiary
                        )
                    ) {
                        Icon(
                            imageVector = if (selected) Icons.Rounded.Check else Icons.Rounded.Add,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(if (selected) "휴지통 선택 해제" else "휴지통 선택", fontWeight = FontWeight.Bold)
                    }
                    Text(
                        text = "선택한 사진은 그리드 아래 “휴지통 이동” 버튼으로 OS 확인창을 거쳐 이동합니다",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        }
    }
}

// ---- Circular face avatar cropped from the MediaStore thumbnail ----

@Composable
private fun FaceAvatar(photoId: String, embedding: FaceEmbedding, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val key = remember(photoId, embedding.left, embedding.top, embedding.right, embedding.bottom) {
        "${embedding.left},${embedding.top},${embedding.right},${embedding.bottom}"
    }
    var bitmap by remember(photoId, key) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(photoId, key) { mutableStateOf(false) }
    LaunchedEffect(photoId, key) {
        failed = false
        bitmap = withContext(Dispatchers.IO) {
            runCatching {
                val volume = photoId.substringBeforeLast(':', "")
                val mediaId = photoId.substringAfterLast(':', "").toLongOrNull() ?: return@runCatching null
                if (volume.isEmpty() || mediaId <= 0L) return@runCatching null
                val uri = ContentUris.withAppendedId(MediaStore.Images.Media.getContentUri(volume), mediaId)
                val thumb = context.contentResolver.loadThumbnail(uri, Size(AVATAR_THUMB, AVATAR_THUMB), null)
                val cut = cropFaceSquare(thumb, embedding.left, embedding.top, embedding.right, embedding.bottom)
                if (cut !== thumb) runCatching { thumb.recycle() }
                cut
            }.getOrNull()
        }
        if (bitmap == null) failed = true
    }
    val image = bitmap
    if (image != null) {
        Image(
            bitmap = image.asImageBitmap(),
            contentDescription = "얼굴 아바타",
            contentScale = ContentScale.Crop,
            modifier = modifier.clip(CircleShape)
        )
    } else {
        Box(
            modifier = modifier.clip(CircleShape).background(MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            if (failed) {
                Icon(
                    Icons.Rounded.Person,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(28.dp)
                )
            } else {
                CircularProgressIndicator(
                    modifier = Modifier.size(18.dp),
                    strokeWidth = 2.dp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private const val AVATAR_THUMB = 512
private const val MAX_NAME_LENGTH = 20

// Square crop around the normalized face box with a small margin, clamped to the bitmap bounds.
private fun cropFaceSquare(source: Bitmap, left: Float, top: Float, right: Float, bottom: Float): Bitmap? {
    val w = source.width
    val h = source.height
    if (w <= 0 || h <= 0) return null
    val boxW = ((right - left) * w).coerceAtLeast(1f)
    val boxH = ((bottom - top) * h).coerceAtLeast(1f)
    val cx = (left + right) * 0.5f * w
    val cy = (top + bottom) * 0.5f * h
    val side = (max(boxW, boxH) * 1.35f).roundToInt().coerceIn(8, minOf(w, h))
    val x0 = (cx - side / 2f).roundToInt().coerceIn(0, w - side)
    val y0 = (cy - side / 2f).roundToInt().coerceIn(0, h - side)
    return try {
        val cut = Bitmap.createBitmap(source, x0, y0, side, side)
        // createBitmap returns the source itself when the crop covers the whole image; copy so the
        // caller can recycle the thumbnail safely.
        if (cut === source) cut.copy(Bitmap.Config.ARGB_8888, false) else cut
    } catch (e: Exception) {
        null
    }
}
