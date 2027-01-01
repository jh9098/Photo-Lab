package com.photolab.personal.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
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
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.photolab.personal.data.CategoryPhoto
import com.photolab.personal.data.CategorySummary
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.PhotoCategory
import com.photolab.personal.data.PhotoCategoryRules

// DEV14: on-device AI photo classification screen (ML Kit bundled models, completely offline).
// Empty hero -> running progress with live category counts -> category overview cards -> 3-column photo grid
// with filter chips, a lightbox preview, and a floating selection bar for the safe OS trash request
// (MediaStore.createTrashRequest, restorable for 30 days; nothing is ever permanently deleted here).
@Composable
fun CategoryScreen(
    hasPhotoAccess: Boolean,
    running: Boolean,
    done: Int,
    total: Int,
    photos: List<CategoryPhoto>,
    analyzed: Boolean,
    liveCounts: Map<PhotoCategory, Int>,
    selected: Set<String>,
    notice: String?,
    trashMessage: String?,
    trashTone: BannerTone,
    onBack: () -> Unit,
    onRequestPermission: () -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onTrash: (List<String>) -> Unit
) {
    var detail by remember { mutableStateOf(false) }
    var filter by remember { mutableStateOf<PhotoCategory?>(null) }
    var lightboxId by remember { mutableStateOf<String?>(null) }

    // A new run (or a permission-scope reset) starts from the overview again.
    LaunchedEffect(analyzed, running) {
        if (running || !analyzed) {
            detail = false
            filter = null
            lightboxId = null
        }
    }

    val summaries = remember(photos) { PhotoCategoryRules.summarize(photos) }
    val counts = remember(photos) { PhotoCategoryRules.countMap(photos) }
    val filtered = remember(photos, filter) { PhotoCategoryRules.filter(photos, filter) }
    val selectedBytes = remember(photos, selected) { PhotoCategoryRules.selectedBytes(photos, selected) }
    val lightboxPhoto = lightboxId?.let { id -> photos.firstOrNull { it.id == id } }

    Box(modifier = Modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            CategoryHeader(
                subtitle = when {
                    detail -> filter?.let { "${it.label} · ${DisplayFormat.countLabel(filtered.size)}장" } ?: "전체 사진 ${DisplayFormat.countLabel(filtered.size)}장"
                    analyzed -> "${DisplayFormat.countLabel(photos.size)}장 분류 완료 · 총 ${DisplayFormat.formatBytes(PhotoCategoryRules.totalBytes(photos))}"
                    else -> "온디바이스 자동 분류 · 인물 / 아이 후보 / 풍경 / 음식 / 문서 / 물건"
                },
                onBack = {
                    when {
                        running -> Unit
                        detail -> {
                            detail = false
                            filter = null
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
                running -> CategoryRunningProgress(done = done, total = total, liveCounts = liveCounts, onCancel = onCancel)
                !analyzed -> CategoryEmptyHero(
                    hasPhotoAccess = hasPhotoAccess,
                    permissionDeniedNotice = notice != null,
                    onStart = onStart,
                    onRequestPermission = onRequestPermission
                )
                detail -> CategoryDetailView(
                    photos = photos,
                    counts = counts,
                    filter = filter,
                    onFilterChange = { filter = it },
                    filtered = filtered,
                    selected = selected,
                    onOpenPhoto = { id -> lightboxId = id },
                    onToggle = onToggle
                )
                else -> CategoryOverview(
                    photos = photos,
                    summaries = summaries,
                    onOpenAll = {
                        filter = null
                        detail = true
                    },
                    onOpenCategory = { cat ->
                        filter = cat
                        detail = true
                    },
                    onRestart = onStart
                )
            }
        }
        AnimatedVisibility(
            // DEV16: the bar stays visible in the detail view even with nothing selected, so
            // "전체 선택" (current category filter) and "전체 해제" are always reachable.
            visible = analyzed && !running && detail,
            enter = fadeIn() + slideInVertically { it / 2 },
            exit = fadeOut() + slideOutVertically { it / 2 },
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            CategorySelectionBar(
                selectedCount = selected.size,
                selectedBytes = selectedBytes,
                filteredCount = filtered.size,
                onSelectAll = { onSelectAll(filtered.map { it.id }) },
                onClear = onClearSelection,
                onTrash = { onTrash(selected.toList()) }
            )
        }
    }

    if (lightboxPhoto != null) {
        CategoryLightbox(
            photo = lightboxPhoto,
            selected = lightboxPhoto.id in selected,
            onToggleSelect = { onToggle(lightboxPhoto.id) },
            onDismiss = { lightboxId = null }
        )
    }
}

@Composable
private fun CategoryHeader(subtitle: String, onBack: () -> Unit) {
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
                    text = "AI 사진 분류",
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

// ---- Running state: progress bar + count + live category counters + stop ----

@Composable
private fun ColumnScope.CategoryRunningProgress(
    done: Int,
    total: Int,
    liveCounts: Map<PhotoCategory, Int>,
    onCancel: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val fraction = if (total > 0) (done.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(Brush.linearGradient(heroGradient()))
                .padding(20.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp, color = Color.White)
                    Text(
                        text = "사진을 분류하는 중",
                        color = Color.White,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                }
                LinearProgressIndicator(
                    progress = { fraction },
                    modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                    color = Color.White,
                    trackColor = Color.White.copy(alpha = 0.22f)
                )
                Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "${DisplayFormat.countLabel(done)}",
                        color = Color.White,
                        style = MaterialTheme.typography.headlineSmall,
                        fontWeight = FontWeight.Black
                    )
                    Text(
                        text = "/ ${DisplayFormat.countLabel(total)}장 · ${(fraction * 100f).toInt()}%",
                        color = Color.White.copy(alpha = 0.84f),
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(bottom = 4.dp)
                    )
                }
                Text(
                    text = "기본 모델이 기기 안에서만 분석합니다 · 결과는 분류가 끝나면 자동 저장",
                    color = Color.White.copy(alpha = 0.80f),
                    style = MaterialTheme.typography.labelSmall
                )
            }
        }
        Text("실시간 카테고리", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
        if (liveCounts.isEmpty()) {
            Text(
                text = "첫 사진을 분류하는 중입니다…",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
        } else {
            PhotoCategory.values().filter { (liveCounts[it] ?: 0) > 0 }.toList().chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cat ->
                        LiveCountCard(category = cat, count = liveCounts[cat] ?: 0, modifier = Modifier.weight(1f))
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        OutlinedButton(
            onClick = onCancel,
            modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
            Text("중단", fontWeight = FontWeight.SemiBold)
        }
        Text(
            text = "중단해도 그때까지 분류된 사진은 결과로 남습니다",
            style = MaterialTheme.typography.labelSmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun LiveCountCard(category: PhotoCategory, count: Int, modifier: Modifier = Modifier) {
    val scheme = MaterialTheme.colorScheme
    Surface(modifier = modifier, shape = RoundedCornerShape(16.dp), color = scheme.surfaceVariant) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            CategoryEmojiBadge(category = category, size = 34.dp, fontSize = 16)
            Column(Modifier.weight(1f)) {
                Text(
                    text = category.label,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${DisplayFormat.countLabel(count)}장",
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

// ---- Empty hero (before the first analysis) ----

@Composable
private fun ColumnScope.CategoryEmptyHero(
    hasPhotoAccess: Boolean,
    permissionDeniedNotice: Boolean,
    onStart: () -> Unit,
    onRequestPermission: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .weight(1f)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 8.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(heroGradient()))
                .padding(22.dp)
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(shape = CircleShape, color = Color.White.copy(alpha = 0.18f)) {
                    Text("✨", fontSize = 22.sp, modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp))
                }
                Text(
                    text = "사진을 자동으로 분류해요",
                    color = Color.White,
                    style = MaterialTheme.typography.headlineSmall,
                    fontWeight = FontWeight.Black
                )
                Text(
                    text = "인물 · 아이 후보 · 눈 감음 · 풍경 · 음식 · 반려동물 · 문서 · 물건 · 스크린샷\n기본 AI 모델이 기기 안에서 직접 사진을 살펴봅니다",
                    color = Color.White.copy(alpha = 0.86f),
                    style = MaterialTheme.typography.bodySmall
                )
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    HeroPill("오프라인")
                    HeroPill("인터넷 0")
                    HeroPill("원본 보존")
                }
            }
        }
        SectionCard(title = "분류되는 카테고리") {
            PhotoCategory.values().toList().chunked(2).forEach { row ->
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { cat ->
                        Row(
                            modifier = Modifier.weight(1f),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            CategoryEmojiBadge(category = cat, size = 30.dp, fontSize = 14)
                            Column {
                                Text(
                                    text = cat.label,
                                    style = MaterialTheme.typography.labelMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                if (cat == PhotoCategory.BABY_CANDIDATE) {
                                    Text(
                                        text = PhotoCategoryRules.BABY_HINT,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                        }
                    }
                    if (row.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
        SectionCard(title = "예상 시간") {
            Text(
                text = "사진 100장당 약 10~20초 · 1,000장이면 2~4분, 9,000장이면 15~30분 정도 걸려요. 중간에 중단해도 그때까지 분류된 사진은 결과로 남고, 끝나면 자동 저장되어 다음에 열면 바로 보여요.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "“아이·아기 후보”는 기본 라벨 모델에 나이 분류가 없어 Baby / Toddler / Child 라벨이 충분히 높을 때만 표시합니다. " + PhotoCategoryRules.DISCLAIMER + ".",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
        if (!hasPhotoAccess) {
            Text(
                text = if (permissionDeniedNotice) "사진 접근 권한이 아직 필요합니다. 권한을 허용하면 분류를 시작할 수 있어요."
                else "사진 접근 권한을 허용하면 자동 분류를 시작할 수 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onRequestPermission,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("사진 접근 권한 요청", fontWeight = FontWeight.SemiBold)
            }
        } else {
            Button(
                onClick = onStart,
                modifier = Modifier.fillMaxWidth().height(58.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(8.dp))
                Text(
                    text = "분류 시작",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }
}

@Composable
private fun HeroPill(text: String) {
    Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.18f)) {
        Text(
            text = text,
            color = Color.White,
            style = MaterialTheme.typography.labelSmall,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1
        )
    }
}

// ---- Overview: 2-column category cards with representative thumbnails ----

@Composable
private fun ColumnScope.CategoryOverview(
    photos: List<CategoryPhoto>,
    summaries: List<CategorySummary>,
    onOpenAll: () -> Unit,
    onOpenCategory: (PhotoCategory) -> Unit,
    onRestart: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 8.dp, bottom = 28.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        item(span = { GridItemSpan(maxLineSpan) }) {
            OverviewHeader(photos = photos, summaries = summaries, onOpenAll = onOpenAll, onRestart = onRestart)
        }
        if (summaries.isEmpty()) {
            item(span = { GridItemSpan(maxLineSpan) }) {
                SectionCard {
                    Text(
                        text = "분류된 사진이 없습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        } else {
            items(items = summaries, key = { it.category.name }) { summary ->
                CategoryCard(summary = summary, onClick = { onOpenCategory(summary.category) })
            }
        }
    }
}

@Composable
private fun OverviewHeader(
    photos: List<CategoryPhoto>,
    summaries: List<CategorySummary>,
    onOpenAll: () -> Unit,
    onRestart: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "분류한 사진",
                        style = MaterialTheme.typography.labelMedium,
                        color = scheme.onSurfaceVariant
                    )
                    Text(
                        text = "${DisplayFormat.countLabel(photos.size)}장",
                        style = MaterialTheme.typography.headlineMedium,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    Text(
                        text = "${DisplayFormat.formatBytes(PhotoCategoryRules.totalBytes(photos))} · ${summaries.size}개 카테고리",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                OutlinedButton(
                    onClick = onRestart,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                ) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(5.dp))
                    Text("다시 분류", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                }
            }
            Button(
                onClick = onOpenAll,
                modifier = Modifier.fillMaxWidth().height(46.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("전체 사진 그리드 보기", fontWeight = FontWeight.Bold)
            }
            Text(
                text = "카테고리를 누르면 모아 볼 수 있어요 · 사진을 길게 고르지 않아도 탭해서 휴지통 선택",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 2
            )
        }
    }
}

@Composable
private fun CategoryCard(summary: CategorySummary, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    val accent = categoryColor(summary.category)
    val candidate = summary.category == PhotoCategory.BABY_CANDIDATE
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).clickable { onClick() },
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Box(Modifier.fillMaxWidth().height(118.dp)) {
            val cover = summary.coverId
            if (cover != null) {
                PhotoPreview(
                    id = cover,
                    sizePx = 240,
                    modifier = Modifier.fillMaxSize(),
                    contentScale = ContentScale.Crop
                )
            }
            Box(
                modifier = Modifier.fillMaxSize().background(
                    Brush.verticalGradient(
                        listOf(Color.Black.copy(alpha = 0.10f), Color.Black.copy(alpha = 0.72f))
                    )
                )
            )
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = accent,
                modifier = Modifier.align(Alignment.TopStart).padding(9.dp)
            ) {
                Text(
                    text = categoryEmoji(summary.category),
                    fontSize = 15.sp,
                    modifier = Modifier.padding(horizontal = 7.dp, vertical = 4.dp)
                )
            }
            if (candidate) {
                Surface(
                    shape = RoundedCornerShape(50),
                    color = Color.White.copy(alpha = 0.24f),
                    modifier = Modifier.align(Alignment.TopEnd).padding(9.dp)
                ) {
                    Text(
                        text = PhotoCategoryRules.BABY_HINT,
                        color = Color.White,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Column(
                modifier = Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(1.dp)
            ) {
                Text(
                    text = summary.category.label,
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${DisplayFormat.countLabel(summary.count)}장 · ${DisplayFormat.formatBytes(summary.bytes)}",
                    color = Color.White.copy(alpha = 0.90f),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(accent))
            Text(
                text = if (candidate) PhotoCategoryRules.DISCLAIMER else "탭해서 사진 모아보기",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

// ---- Detail: filter chips + 3-column rounded photo grid ----

@Composable
private fun ColumnScope.CategoryDetailView(
    photos: List<CategoryPhoto>,
    counts: Map<PhotoCategory, Int>,
    filter: PhotoCategory?,
    onFilterChange: (PhotoCategory?) -> Unit,
    filtered: List<CategoryPhoto>,
    selected: Set<String>,
    onOpenPhoto: (String) -> Unit,
    onToggle: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 20.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        FilterChipPill(
            label = "전체",
            count = photos.size,
            active = filter == null,
            onClick = { onFilterChange(null) }
        )
        PhotoCategory.values().forEach { cat ->
            FilterChipPill(
                label = cat.shortLabel,
                count = counts[cat] ?: 0,
                active = filter == cat,
                onClick = { onFilterChange(cat) }
            )
        }
    }
    if (filter != null && PhotoCategoryRules.isCandidate(filter)) {
        Surface(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            shape = RoundedCornerShape(14.dp),
            color = scheme.tertiaryContainer
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    Icons.Rounded.Warning,
                    contentDescription = null,
                    tint = scheme.onTertiaryContainer,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = PhotoCategoryRules.CANDIDATE_NOTICE,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.onTertiaryContainer,
                    maxLines = 2
                )
            }
        }
    }
    if (filtered.isEmpty()) {
        Box(
            modifier = Modifier.fillMaxWidth().weight(1f).padding(24.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = "이 카테고리의 사진이 없습니다",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        return
    }
    LazyVerticalGrid(
        columns = GridCells.Fixed(3),
        modifier = Modifier.fillMaxWidth().weight(1f),
        contentPadding = PaddingValues(start = 20.dp, end = 20.dp, top = 10.dp, bottom = 176.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        items(items = filtered, key = { it.id }) { photo ->
            PhotoGridCell(
                photo = photo,
                selected = photo.id in selected,
                onOpen = { onOpenPhoto(photo.id) },
                onToggle = { onToggle(photo.id) }
            )
        }
    }
}

@Composable
private fun FilterChipPill(label: String, count: Int, active: Boolean, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Surface(
        shape = RoundedCornerShape(50),
        color = if (active) scheme.primary else scheme.surfaceVariant,
        modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onClick() }
    ) {
        Row(
            modifier = Modifier.padding(start = 12.dp, end = 7.dp, top = 7.dp, bottom = 7.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp)
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                maxLines = 1
            )
            Surface(
                shape = RoundedCornerShape(50),
                color = if (active) scheme.onPrimary.copy(alpha = 0.22f) else scheme.surface
            ) {
                Text(
                    text = DisplayFormat.countLabel(count),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 1.dp)
                )
            }
        }
    }
}

@Composable
private fun PhotoGridCell(
    photo: CategoryPhoto,
    selected: Boolean,
    onOpen: () -> Unit,
    onToggle: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val scale by animateFloatAsState(targetValue = if (selected) 0.93f else 1f, label = "photoCellScale")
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
            id = photo.id,
            sizePx = 320,
            modifier = Modifier.fillMaxSize(),
            contentScale = ContentScale.Crop
        )
        if (selected) {
            Box(Modifier.fillMaxSize().background(scheme.primary.copy(alpha = 0.20f)))
            Box(Modifier.fillMaxSize().border(3.dp, scheme.primary, RoundedCornerShape(14.dp)))
        }
        // Selection toggle in the corner so a tap on the photo itself always opens the lightbox.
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
        if (photo.categories.size > 1) {
            Row(
                modifier = Modifier.align(Alignment.BottomStart).padding(6.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                photo.categories.take(4).forEach { cat ->
                    Box(Modifier.size(6.dp).clip(CircleShape).background(categoryColor(cat)))
                }
            }
        }
    }
}

// ---- Floating selection bar ----

@Composable
private fun CategorySelectionBar(
    selectedCount: Int,
    selectedBytes: Long,
    filteredCount: Int,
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
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "선택한 ${DisplayFormat.countLabel(selectedCount)}장",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = DisplayFormat.formatBytes(selectedBytes),
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1
                    )
                }
                TextButton(
                    onClick = onSelectAll,
                    enabled = filteredCount > 0,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                ) {
                    Text(
                        text = "전체 선택 (${DisplayFormat.countLabel(filteredCount)})",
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
                    Text("전체 해제", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold, maxLines = 1)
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

// ---- Lightbox preview ----

@Composable
private fun CategoryLightbox(
    photo: CategoryPhoto,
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
                        id = photo.id,
                        sizePx = 1080,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Fit
                    )
                }
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp).padding(top = 10.dp, bottom = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        photo.categories.forEach { cat ->
                            val accent = categoryColor(cat)
                            Surface(shape = RoundedCornerShape(50), color = accent.copy(alpha = 0.16f)) {
                                Text(
                                    text = PhotoCategoryRules.tagText(photo, cat),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = accent,
                                    maxLines = 1,
                                    modifier = Modifier.padding(horizontal = 9.dp, vertical = 5.dp)
                                )
                            }
                        }
                    }
                    if (photo.categories.any { PhotoCategoryRules.isCandidate(it) }) {
                        Text(
                            text = PhotoCategoryRules.CANDIDATE_NOTICE,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                    Text(
                        text = photo.name.ifBlank { "이름 없는 사진" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = listOfNotNull(
                            DisplayFormat.formatDate(photo.takenAt).takeIf { it.isNotEmpty() },
                            DisplayFormat.formatBytes(photo.bytes),
                            DisplayFormat.folderLabel(photo.relativePath)
                        ).joinToString(" · "),
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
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

// ---- Shared small visuals ----

@Composable
private fun CategoryEmojiBadge(category: PhotoCategory, size: androidx.compose.ui.unit.Dp, fontSize: Int) {
    val accent = categoryColor(category)
    Box(
        modifier = Modifier.size(size).clip(RoundedCornerShape(11.dp)).background(accent.copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Text(text = categoryEmoji(category), fontSize = fontSize.sp)
    }
}

@Composable
private fun heroGradient(): List<Color> {
    val dark = isSystemInDarkTheme()
    return if (dark) listOf(Color(0xFF1E355E), Color(0xFF17324D))
    else listOf(Color(0xFF2E62D9), Color(0xFF4C8DF0))
}

@Composable
private fun categoryColor(category: PhotoCategory): Color {
    val dark = isSystemInDarkTheme()
    return when (category) {
        PhotoCategory.PEOPLE -> if (dark) Color(0xFF8AB8FF) else Color(0xFF2E62D9)
        PhotoCategory.BABY_CANDIDATE -> if (dark) Color(0xFFFF9EC4) else Color(0xFFD9447F)
        PhotoCategory.SMILE_CLOSED_EYES -> if (dark) Color(0xFFC3B0FF) else Color(0xFF6D4FD8)
        PhotoCategory.LANDSCAPE -> if (dark) Color(0xFF63D9B4) else Color(0xFF0F8A6C)
        PhotoCategory.FOOD -> if (dark) Color(0xFFFFB866) else Color(0xFFD97706)
        PhotoCategory.PET -> if (dark) Color(0xFFFFC08A) else Color(0xFFB05A1C)
        PhotoCategory.DOCUMENT -> if (dark) Color(0xFFB4C4DC) else Color(0xFF4E607C)
        PhotoCategory.OBJECT -> if (dark) Color(0xFF7CD4E8) else Color(0xFF1F7F94)
        PhotoCategory.SCREENSHOT -> if (dark) Color(0xFFA9B8CE) else Color(0xFF5A6880)
        PhotoCategory.OTHER -> if (dark) Color(0xFFB4BECC) else Color(0xFF6B7688)
    }
}

private fun categoryEmoji(category: PhotoCategory): String = when (category) {
    PhotoCategory.PEOPLE -> "👤"
    PhotoCategory.BABY_CANDIDATE -> "👶"
    PhotoCategory.SMILE_CLOSED_EYES -> "😌"
    PhotoCategory.LANDSCAPE -> "🏞️"
    PhotoCategory.FOOD -> "🍽️"
    PhotoCategory.PET -> "🐾"
    PhotoCategory.DOCUMENT -> "📄"
    PhotoCategory.OBJECT -> "📦"
    PhotoCategory.SCREENSHOT -> "📱"
    PhotoCategory.OTHER -> "🗂️"
}
