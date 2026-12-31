package com.photolab.personal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.List
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CheckboxDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.photolab.personal.PhotoScope
import com.photolab.personal.data.AssetDisplayMeta
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.ReviewGroup
import com.photolab.personal.data.ReviewStore
import com.photolab.personal.data.TrashPolicy

@Composable
fun ResultsScreen(
    scope: PhotoScope,
    selectedType: String,
    onSelectType: (String) -> Unit,
    groups: List<ReviewGroup>,
    meta: Map<String, AssetDisplayMeta>,
    archived: Boolean,
    restored: Boolean,
    listNotice: String?,
    preview: Boolean,
    persist: Boolean,
    store: ReviewStore,
    running: Boolean,
    sdkInt: Int,
    trashMessage: String?,
    trashTone: BannerTone,
    onStartScan: () -> Unit,
    onTrash: (List<String>) -> Unit,
    onToggleTrash: (ReviewGroup, String) -> Unit
) {
    val rows = groups.filter { it.type == selectedType }
    Column(
        modifier = Modifier.fillMaxSize().padding(horizontal = 20.dp).padding(top = 4.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        if (restored) NoticeBanner("복원된 백업 결과 · 사진이 바뀌었다면 다시 분석해 주세요", BannerTone.INFO)
        if (archived && !restored) NoticeBanner("이전 분석 기록 · 최신 상태 확인은 재분석 필요", BannerTone.WARNING)
        if (listNotice != null) NoticeBanner(listNotice, BannerTone.WARNING)
        if (trashMessage != null) NoticeBanner(trashMessage, trashTone)

        if (groups.isEmpty()) {
            EmptyResults(type = selectedType, running = running, onStartScan = onStartScan)
        } else {
            SegmentedTabs(selected = selectedType, groups = groups, onSelect = onSelectType)
            SummaryBar(rows = rows, type = selectedType)

            val scopeFull = scope == PhotoScope.FULL
            val tabCandidates = TrashPolicy.tabCandidates(groups, selectedType) { group -> store.selected(group) }
            val tabBytes = DisplayFormat.bytesForIds(tabCandidates, groups)
            val tabLockedReason = TrashPolicy.lockedReason(sdkInt, scopeFull, archived, running)
            val tabCanRequest = TrashPolicy.canRequest(sdkInt, scopeFull, archived, running, tabCandidates.size)
            TrashBar(
                type = selectedType,
                candidateCount = tabCandidates.size,
                bytes = tabBytes,
                canRequest = tabCanRequest,
                lockedReason = tabLockedReason,
                onClick = { onTrash(tabCandidates) }
            )

            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth(),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                if (rows.isEmpty()) {
                    item { EmptyTypeCard(type = selectedType) }
                } else {
                    items(rows, key = { it.key }) { group ->
                        GroupCard(
                            group = group,
                            meta = meta,
                            preview = preview,
                            persist = persist,
                            store = store,
                            sdkInt = sdkInt,
                            scopeFull = scopeFull,
                            archived = archived,
                            running = running,
                            onTrashGroup = onTrash,
                            onToggleTrash = onToggleTrash
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SegmentedTabs(selected: String, groups: List<ReviewGroup>, onSelect: (String) -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(scheme.surfaceVariant)
            .padding(3.dp),
        horizontalArrangement = Arrangement.spacedBy(3.dp)
    ) {
        // DEV12: 4 segments (A/B/C/V) stay inside a 390dp width without horizontal overflow.
        listOf("A", "B", "C", "V").forEach { type ->
            val active = type == selected
            val count = groups.count { it.type == type }
            val container = if (active) scheme.primary else Color.Transparent
            val content = if (active) scheme.onPrimary else scheme.onSurfaceVariant
            Row(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(container)
                    .clickable { onSelect(type) }
                    .padding(horizontal = 3.dp, vertical = 9.dp),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = DisplayFormat.typeShortLabel(type),
                    color = content,
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                    maxLines = 1,
                    softWrap = false
                )
                Spacer(Modifier.width(3.dp))
                Box(
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .background(if (active) scheme.onPrimary.copy(alpha = 0.22f) else scheme.surface)
                        .padding(horizontal = 4.dp, vertical = 1.dp)
                ) {
                    Text(
                        text = count.toString(),
                        color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun SummaryBar(rows: List<ReviewGroup>, type: String) {
    val scheme = MaterialTheme.colorScheme
    val reclaim = DisplayFormat.reclaimableBytes(rows, type)
    val checkboxMode = TrashPolicy.isCheckboxType(type)
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = scheme.surface,
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Text(
                text = "${DisplayFormat.typeLabel(type)} · ${DisplayFormat.countLabel(rows.size)}그룹 · ${DisplayFormat.countLabel(rows.sumOf { it.ids.size })}장",
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = if (checkboxMode) {
                    val checked = rows.sumOf { group -> group.ids.count { it in group.trashIds } }
                    "선택한 ${DisplayFormat.countLabel(checked)}장 · 약 ${DisplayFormat.formatBytes(reclaim)} 확보 가능"
                } else {
                    "약 ${DisplayFormat.formatBytes(reclaim)} 확보 가능 · 원본 보존 기준"
                },
                style = MaterialTheme.typography.bodySmall,
                color = scheme.primary,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
private fun TrashBar(
    type: String,
    candidateCount: Int,
    bytes: Long,
    canRequest: Boolean,
    lockedReason: String?,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val checkboxMode = TrashPolicy.isCheckboxType(type)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Button(
            onClick = onClick,
            enabled = canRequest,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp),
            colors = ButtonDefaults.buttonColors(
                containerColor = scheme.tertiary,
                contentColor = scheme.onTertiary,
                disabledContainerColor = scheme.surfaceVariant,
                disabledContentColor = scheme.onSurfaceVariant
            )
        ) {
            Text(
                text = when {
                    checkboxMode && candidateCount > 0 -> "선택한 ${DisplayFormat.countLabel(candidateCount)}장 휴지통 이동"
                    checkboxMode -> TrashPolicy.CHECK_HINT
                    candidateCount > 0 -> "전체 ${DisplayFormat.countLabel(candidateCount)}장 한 번에 휴지통 이동"
                    else -> "정리 후보 없음"
                },
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (lockedReason != null) {
            Text(lockedReason, style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
        } else if (candidateCount > 0) {
            val base = if (checkboxMode) {
                "선택한 ${DisplayFormat.countLabel(candidateCount)}장 · 확보 예상 ${DisplayFormat.formatBytes(bytes)}"
            } else {
                "확보 예상 ${DisplayFormat.formatBytes(bytes)}"
            }
            val notice = TrashPolicy.queueNotice(candidateCount)
            Text(
                text = if (notice != null) "$base · $notice" else "$base · ${TrashPolicy.RECOVER_HINT}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        } else if (checkboxMode) {
            Text(
                text = "${TrashPolicy.CHECK_HINT} · 체크한 사진만 휴지통으로 이동합니다",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun GroupCard(
    group: ReviewGroup,
    meta: Map<String, AssetDisplayMeta>,
    preview: Boolean,
    persist: Boolean,
    store: ReviewStore,
    sdkInt: Int,
    scopeFull: Boolean,
    archived: Boolean,
    running: Boolean,
    onTrashGroup: (List<String>) -> Unit,
    onToggleTrash: (ReviewGroup, String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val checkboxMode = TrashPolicy.isCheckboxType(group.type)
    val isVideo = group.type == "V"
    var keep by remember(group.key) {
        mutableStateOf(if (!checkboxMode && persist && preview) store.selected(group) else group.recommended)
    }
    var zoomId by remember(group.key) { mutableStateOf<String?>(null) }
    val folderLabels = group.ids.map { DisplayFormat.folderLabel(meta[it]?.folder) }.distinct()
    val folderText = if (folderLabels.size == 1) folderLabels[0] else "여러 폴더"
    val reclaim = if (checkboxMode) 0L else DisplayFormat.bytesExcept(group, keep)
    val candidates = TrashPolicy.groupCandidates(group, keep)
    val canTrash = TrashPolicy.canRequest(sdkInt, scopeFull, archived, running, candidates.size)
    val accent = typeColor(group.type)

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Pill(DisplayFormat.typeLabel(group.type), accent.copy(alpha = 0.16f), accent)
                Pill(folderText, scheme.surfaceVariant, scheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    text = "${group.ids.size}장",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onSurfaceVariant,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (checkboxMode) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("지울 사진 ", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Text(
                        text = "${candidates.size}장 선택",
                        style = MaterialTheme.typography.labelLarge,
                        color = if (candidates.isEmpty()) scheme.onSurfaceVariant else scheme.error,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = " · 보존 추천 ${DisplayFormat.fileName(meta[group.recommended])}",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("확보 가능 ", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Text(
                        text = DisplayFormat.formatBytes(reclaim),
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = " · ${DisplayFormat.fileName(meta[keep])} 보존",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
            }
            group.ids.forEach { id ->
                MemberRow(
                    id = id,
                    group = group,
                    keep = keep,
                    meta = meta[id],
                    preview = preview,
                    checkboxMode = checkboxMode,
                    checked = id in group.trashIds,
                    isVideo = isVideo,
                    onSelect = {
                        if (checkboxMode) {
                            onToggleTrash(group, id)
                        } else {
                            keep = id
                            if (persist) store.select(group, id)
                        }
                    },
                    onZoom = { zoomId = id }
                )
            }
            OutlinedButton(
                onClick = { onTrashGroup(candidates) },
                enabled = canTrash,
                modifier = Modifier.fillMaxWidth().height(44.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(
                    contentColor = if (checkboxMode) scheme.error else scheme.tertiary,
                    disabledContentColor = scheme.onSurfaceVariant
                )
            ) {
                Text(
                    text = when {
                        checkboxMode && candidates.isEmpty() -> TrashPolicy.CHECK_HINT
                        checkboxMode -> "선택한 ${candidates.size}장 휴지통 이동"
                        else -> "나머지 ${candidates.size}장 휴지통 이동"
                    },
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.SemiBold
                )
            }
            if (checkboxMode) {
                Text(
                    text = "체크한 사진만 휴지통으로 이동합니다 · 보존 추천은 참고용입니다",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }

    val currentZoom = zoomId
    if (currentZoom != null) {
        ZoomDialog(
            group = group,
            zoomId = currentZoom,
            keep = keep,
            meta = meta[currentZoom],
            preview = preview,
            checkboxMode = checkboxMode,
            checked = currentZoom in group.trashIds,
            onSwitch = { zoomId = it },
            onKeep = {
                keep = currentZoom
                if (persist) store.select(group, currentZoom)
                zoomId = null
            },
            onToggle = { onToggleTrash(group, currentZoom) },
            onDismiss = { zoomId = null }
        )
    }
}

@Composable
private fun MemberRow(
    id: String,
    group: ReviewGroup,
    keep: String,
    meta: AssetDisplayMeta?,
    preview: Boolean,
    checkboxMode: Boolean,
    checked: Boolean,
    isVideo: Boolean,
    onSelect: () -> Unit,
    onZoom: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val selected = if (checkboxMode) checked else id == keep
    val recommended = id == group.recommended
    val container = when {
        checkboxMode && checked -> scheme.errorContainer
        !checkboxMode && selected -> scheme.primaryContainer
        else -> scheme.surfaceVariant.copy(alpha = 0.55f)
    }
    val border = when {
        checkboxMode && checked -> scheme.error
        !checkboxMode && selected -> scheme.primary
        else -> scheme.outlineVariant
    }
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = preview, onClick = onSelect),
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = BorderStroke(if (selected) 1.5.dp else 1.dp, border)
    ) {
        Row(
            modifier = Modifier.padding(8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Box(
                modifier = Modifier
                    .size(72.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.surfaceVariant)
                    .clickable(enabled = preview, onClick = onZoom)
            ) {
                if (preview) {
                    PhotoPreview(id, 256, Modifier.fillMaxSize(), isVideo = isVideo)
                    if (isVideo) {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Box(
                                modifier = Modifier
                                    .size(26.dp)
                                    .clip(RoundedCornerShape(50))
                                    .background(Color.Black.copy(alpha = 0.45f)),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    Icons.Rounded.PlayArrow,
                                    contentDescription = "동영상",
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                    }
                } else {
                    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                        Icon(
                            Icons.Rounded.Lock,
                            contentDescription = null,
                            tint = scheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
            }
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
                Text(
                    text = DisplayFormat.fileName(meta),
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                val info = DisplayFormat.metaLine(meta)
                if (info.isNotEmpty()) {
                    Text(
                        text = info,
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(5.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (recommended) Pill("보존 추천", scheme.primary.copy(alpha = 0.16f), scheme.primary)
                    if (checkboxMode) {
                        if (checked) Pill("삭제 선택", scheme.errorContainer, scheme.onErrorContainer)
                        else if (!recommended) Text("검토 후보", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                    } else {
                        if (selected) Pill("보존 선택", scheme.secondaryContainer, scheme.onSecondaryContainer)
                        if (!recommended && !selected) {
                            Text("검토 후보", style = MaterialTheme.typography.labelSmall, color = scheme.onSurfaceVariant)
                        }
                    }
                }
            }
            if (checkboxMode) {
                Checkbox(
                    checked = checked,
                    onCheckedChange = { onSelect() },
                    enabled = preview,
                    colors = CheckboxDefaults.colors(
                        checkedColor = scheme.error,
                        uncheckedColor = scheme.outline,
                        checkmarkColor = scheme.onError
                    )
                )
            } else {
                RadioButton(
                    selected = selected,
                    onClick = onSelect,
                    enabled = preview,
                    colors = RadioButtonDefaults.colors(
                        selectedColor = scheme.primary,
                        unselectedColor = scheme.outline
                    )
                )
            }
        }
    }
}

@Composable
private fun ZoomDialog(
    group: ReviewGroup,
    zoomId: String,
    keep: String,
    meta: AssetDisplayMeta?,
    preview: Boolean,
    checkboxMode: Boolean,
    checked: Boolean,
    onSwitch: (String) -> Unit,
    onKeep: () -> Unit,
    onToggle: () -> Unit,
    onDismiss: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val isVideo = group.type == "V"
    val others = group.ids.filter { it != zoomId }.take(6)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = scheme.surface,
        shape = RoundedCornerShape(26.dp),
        title = {
            Text(
                text = DisplayFormat.fileName(meta),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(250.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(scheme.surfaceVariant)
                        .clickable(enabled = preview && checkboxMode) { onToggle() },
                    contentAlignment = Alignment.Center
                ) {
                    if (preview) {
                        PhotoPreview(zoomId, 1024, Modifier.fillMaxSize(), ContentScale.Fit, isVideo = isVideo)
                        if (isVideo) {
                            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                Box(
                                    modifier = Modifier
                                        .size(46.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(Color.Black.copy(alpha = 0.45f)),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        Icons.Rounded.PlayArrow,
                                        contentDescription = "동영상",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    } else {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Icon(
                                Icons.Rounded.Lock,
                                contentDescription = null,
                                tint = scheme.onSurfaceVariant,
                                modifier = Modifier.size(26.dp)
                            )
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "재분석 후 미리보기를 볼 수 있습니다",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
                val info = DisplayFormat.metaLine(meta)
                if (info.isNotEmpty()) {
                    Text(info, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                }
                val folderRaw = meta?.folder?.takeIf { it.isNotBlank() }
                if (folderRaw != null) {
                    Text(
                        text = "폴더 $folderRaw",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                if (meta?.takenAt != null) {
                    Text(
                        text = "촬영 ${DisplayFormat.formatDateTime(meta.takenAt)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                if (checkboxMode) {
                    Text(
                        text = if (checked) "삭제 후보로 체크됨 · 다시 누르면 해제됩니다" else "아직 체크되지 않았습니다 · 지우려면 아래 버튼을 누르세요",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (checked) scheme.error else scheme.onSurfaceVariant
                    )
                }
                if (others.isNotEmpty() && preview) {
                    Text("같은 그룹의 다른 항목", style = MaterialTheme.typography.labelMedium, color = scheme.onSurfaceVariant)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        others.forEach { other ->
                            Box(
                                modifier = Modifier
                                    .size(50.dp)
                                    .clip(RoundedCornerShape(12.dp))
                                    .background(scheme.surfaceVariant)
                                    .clickable { onSwitch(other) }
                            ) {
                                PhotoPreview(other, 128, Modifier.fillMaxSize(), isVideo = isVideo)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("닫기", fontWeight = FontWeight.SemiBold) }
        },
        dismissButton = {
            if (preview && checkboxMode) {
                TextButton(onClick = onToggle) {
                    Text(
                        text = if (checked) "선택 해제" else "지울 사진으로 선택",
                        fontWeight = FontWeight.SemiBold,
                        color = if (checked) scheme.onSurfaceVariant else scheme.error
                    )
                }
            } else if (preview && zoomId != keep) {
                TextButton(onClick = onKeep) { Text("이 사진 보존", fontWeight = FontWeight.SemiBold) }
            }
        }
    )
}

@Composable
private fun EmptyResults(type: String, running: Boolean, onStartScan: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier.fillMaxSize().padding(bottom = 40.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(scheme.surfaceVariant),
            contentAlignment = Alignment.Center
        ) {
            Icon(Icons.Rounded.List, contentDescription = null, tint = scheme.onSurfaceVariant, modifier = Modifier.size(32.dp))
        }
        Spacer(Modifier.height(14.dp))
        Text("분석 결과가 없습니다", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "홈 탭에서 사진 목록을 분석하거나\n설정 탭에서 백업을 불러와 주세요",
            style = MaterialTheme.typography.bodySmall,
            color = scheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        if (!running) {
            Spacer(Modifier.height(14.dp))
            Button(onClick = onStartScan, shape = RoundedCornerShape(16.dp)) {
                Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("사진 목록 분석", fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun EmptyTypeCard(type: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f)
    ) {
        Text(
            text = "${DisplayFormat.typeLabel(type)} 결과가 없습니다",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(vertical = 28.dp)
        )
    }
}
