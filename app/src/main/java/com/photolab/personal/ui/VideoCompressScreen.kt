package com.photolab.personal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.photolab.personal.data.CompressOutcome
import com.photolab.personal.data.CompressPhase
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.StorageItem
import com.photolab.personal.data.VideoCompressCore
import com.photolab.personal.data.VideoCompressPreset
import com.photolab.personal.data.VideoMeta

// DEV16: offline video compression screen (Media3 Transformer).
// The original video is never overwritten: the compressed copy is saved as a NEW file under
// Movies/PhotoLabCompressed/. Only the user's own tap on "원본 휴지통 이동" (after the OS confirmation
// dialog) moves the original to the trash, and that button stays disabled when the compressed file
// is not strictly smaller than the original.
@Composable
fun VideoCompressScreen(
    loading: Boolean,
    videoGranted: Boolean,
    videos: List<StorageItem>,
    selected: StorageItem?,
    meta: VideoMeta?,
    metaLoading: Boolean,
    preset: VideoCompressPreset,
    phase: CompressPhase,
    progress: Int,
    outcome: CompressOutcome?,
    errorMessage: String?,
    originalTrashed: Boolean,
    trashMessage: String?,
    trashTone: BannerTone,
    notice: String?,
    noticeTone: BannerTone,
    onBack: () -> Unit,
    onPickAnother: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onSelectVideo: (StorageItem) -> Unit,
    onSelectPreset: (VideoCompressPreset) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onTrashOriginal: () -> Unit
) {
    if (selected == null) {
        VideoCompressList(
            loading = loading,
            videoGranted = videoGranted,
            videos = videos,
            notice = notice,
            noticeTone = noticeTone,
            onBack = onBack,
            onRequestVideoPermission = onRequestVideoPermission,
            onSelectVideo = onSelectVideo
        )
    } else {
        VideoCompressDetail(
            selected = selected,
            meta = meta,
            metaLoading = metaLoading,
            preset = preset,
            phase = phase,
            progress = progress,
            outcome = outcome,
            errorMessage = errorMessage,
            originalTrashed = originalTrashed,
            trashMessage = trashMessage,
            trashTone = trashTone,
            onBack = onBack,
            onPickAnother = onPickAnother,
            onSelectPreset = onSelectPreset,
            onStart = onStart,
            onCancel = onCancel,
            onTrashOriginal = onTrashOriginal
        )
    }
}

@Composable
private fun VideoCompressList(
    loading: Boolean,
    videoGranted: Boolean,
    videos: List<StorageItem>,
    notice: String?,
    noticeTone: BannerTone,
    onBack: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onSelectVideo: (StorageItem) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(modifier = Modifier.fillMaxSize()) {
        ToolHeader(
            title = "동영상 압축",
            subtitle = "대용량 동영상을 H.265로 압축해 새 파일로 보관",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (notice != null) item { NoticeBanner(notice, noticeTone) }
            item {
                SectionCard(title = "안전 규칙") {
                    Text(
                        text = "· 원본은 절대 덮어쓰지 않습니다\n" +
                            "· 압축본은 Movies/PhotoLabCompressed/에 새 파일로 저장합니다\n" +
                            "· 원본 휴지통 이동은 사용자가 버튼을 눌러 OS 확인을 거쳐야만 합니다 (30일 내 복구)\n" +
                            "· 모든 변환은 기기 안에서만 · 인터넷 권한 0",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
            if (!videoGranted) {
                item {
                    SectionCard(title = "동영상 접근 권한") {
                        Text(
                            text = "동영상 접근 권한을 허용하면 기기에 있는 대용량 동영상을 골라 압축할 수 있습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                        FilledTonalButton(
                            onClick = onRequestVideoPermission,
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text("동영상 접근 권한 허용", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (loading) {
                item {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 24.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.5.dp, color = scheme.primary)
                        Text("동영상 목록을 불러오는 중입니다", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
                    }
                }
            } else if (videos.isEmpty()) {
                item {
                    SectionCard(title = "압축할 동영상 없음") {
                        Text(
                            text = "기기에 저장된 동영상을 찾지 못했습니다. 동영상 접근 권한과 저장된 동영상을 확인해 주세요.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            } else {
                item {
                    Text(
                        text = "대용량 동영상 TOP ${videos.size}",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        text = "압축할 동영상을 누르면 프리셋을 고를 수 있습니다",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                items(videos, key = { it.key }) { item ->
                    VideoCompressPickRow(item = item, onClick = { onSelectVideo(item) })
                }
            }
        }
    }
}

@Composable
private fun VideoCompressPickRow(item: StorageItem, onClick: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { onClick() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    text = item.name.ifBlank { "이름 없는 동영상" },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${DisplayFormat.formatBytes(item.bytes)} · ${DisplayFormat.formatDate(item.takenAt)} · ${DisplayFormat.folderLabel(item.relativePath)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Pill("압축", scheme.primaryContainer, scheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun VideoCompressDetail(
    selected: StorageItem,
    meta: VideoMeta?,
    metaLoading: Boolean,
    preset: VideoCompressPreset,
    phase: CompressPhase,
    progress: Int,
    outcome: CompressOutcome?,
    errorMessage: String?,
    originalTrashed: Boolean,
    trashMessage: String?,
    trashTone: BannerTone,
    onBack: () -> Unit,
    onPickAnother: () -> Unit,
    onSelectPreset: (VideoCompressPreset) -> Unit,
    onStart: () -> Unit,
    onCancel: () -> Unit,
    onTrashOriginal: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val running = phase == CompressPhase.RUNNING
    Column(modifier = Modifier.fillMaxSize()) {
        ToolHeader(
            title = "동영상 압축",
            subtitle = "원본 보존 · 새 파일로 저장 · ${selected.name.ifBlank { "동영상" }}",
            onBack = { if (!running) onBack() }
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard(title = "원본 영상") {
                    Text(
                        text = selected.name.ifBlank { "이름 없는 동영상" },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = "원본 용량 ${DisplayFormat.formatBytes(selected.bytes)} · ${DisplayFormat.formatDate(selected.takenAt)} · ${DisplayFormat.folderLabel(selected.relativePath)}",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    val metaLine = when {
                        meta != null -> {
                            val parts = ArrayList<String>(3)
                            DisplayFormat.resolutionLabel(
                                VideoCompressCore.displayWidth(meta),
                                VideoCompressCore.displayHeight(meta)
                            ).takeIf { it.isNotEmpty() }?.let { parts.add(it) }
                            VideoCompressCore.durationLabel(meta.durationMs).takeIf { it != "-" }?.let { parts.add(it) }
                            if (meta.bitrate > 0) parts.add("%.1f Mbps".format(meta.bitrate / 1_000_000.0))
                            parts.joinToString(" · ")
                        }
                        metaLoading -> "해상도·길이를 읽는 중입니다…"
                        else -> ""
                    }
                    if (metaLine.isNotBlank()) {
                        Text(
                            text = metaLine,
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
            item {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("압축 프리셋", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    VideoCompressPreset.values().forEach { option ->
                        PresetCard(
                            option = option,
                            active = option == preset,
                            enabled = !running && phase != CompressPhase.DONE,
                            meta = meta,
                            onClick = { onSelectPreset(option) }
                        )
                    }
                }
            }
            if (running) {
                item {
                    SectionCard(title = "압축 중") {
                        val pct = progress.coerceIn(0, 100)
                        LinearProgressIndicator(
                            progress = { pct / 100f },
                            modifier = Modifier.fillMaxWidth().height(10.dp).clip(RoundedCornerShape(50)),
                            color = scheme.primary,
                            trackColor = scheme.surfaceVariant
                        )
                        Text(
                            text = "변환 ${pct}% · ${preset.label}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "기기 안에서 H.265로 변환하고 있습니다 · 취소해도 원본은 그대로 남습니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("압축 취소", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            } else if (phase == CompressPhase.DONE && outcome != null) {
                val savings = VideoCompressCore.savings(selected.bytes, outcome.compressedBytes)
                item {
                    SectionCard(title = "압축 완료") {
                        Text(
                            text = "원본 ${DisplayFormat.formatBytes(selected.bytes)} → 압축본 ${DisplayFormat.formatBytes(outcome.compressedBytes)}",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (savings.beneficial)
                                "${VideoCompressCore.savedPercentLabel(savings)} · ${VideoCompressCore.savedBytesLabel(savings)} 절약"
                            else
                                "절감 없음 · 압축본이 원본보다 작지 않습니다",
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Bold,
                            color = if (savings.beneficial) scheme.primary else scheme.error
                        )
                        Text(
                            text = "저장 위치: ${outcome.relativePath}${outcome.displayName}",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        Text(
                            text = "코덱: ${outcome.codecLabel} · 원본은 덮어쓰지 않았습니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        if (savings.beneficial) {
                            if (originalTrashed) {
                                NoticeBanner("원본이 휴지통으로 이동되었습니다 · 30일 내 복구할 수 있습니다 · 압축본은 그대로 보관됩니다", BannerTone.SUCCESS)
                            } else {
                                Button(
                                    onClick = onTrashOriginal,
                                    modifier = Modifier.fillMaxWidth().height(48.dp),
                                    shape = RoundedCornerShape(16.dp),
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = scheme.error,
                                        contentColor = scheme.onError
                                    )
                                ) {
                                    Text("원본 휴지통 이동", fontWeight = FontWeight.Bold)
                                }
                                Text(
                                    text = "OS 확인창을 거치며 30일 내 복구할 수 있습니다 · 압축본은 그대로 남습니다",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        } else {
                            NoticeBanner(
                                "압축본이 원본보다 작지 않습니다. 원본을 지우지 말고 그대로 두는 것을 권장합니다",
                                BannerTone.WARNING
                            )
                        }
                    }
                }
            } else {
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = onStart,
                            modifier = Modifier.fillMaxWidth().height(52.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(
                                text = if (phase == CompressPhase.CANCELLED || phase == CompressPhase.FAILED) "다시 압축 시작" else "압축 시작",
                                fontWeight = FontWeight.Bold
                            )
                        }
                        Text(
                            text = "원본은 그대로 두고 Movies/PhotoLabCompressed/에 새 압축 파일만 만듭니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (phase == CompressPhase.FAILED && errorMessage != null) {
                item { NoticeBanner("압축 실패: $errorMessage", BannerTone.ERROR) }
            }
            if (phase == CompressPhase.CANCELLED) {
                item { NoticeBanner("압축을 취소했습니다 · 원본은 그대로 남아 있습니다", BannerTone.INFO) }
            }
            if (trashMessage != null) {
                item { NoticeBanner(trashMessage, trashTone) }
            }
            if (!running) {
                item {
                    OutlinedButton(
                        onClick = onPickAnother,
                        modifier = Modifier.fillMaxWidth().height(46.dp),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Text("다른 동영상 고르기", fontWeight = FontWeight.SemiBold)
                    }
                }
            }
            item { Spacer(Modifier.height(4.dp)) }
        }
    }
}

@Composable
private fun PresetCard(
    option: VideoCompressPreset,
    active: Boolean,
    enabled: Boolean,
    meta: VideoMeta?,
    onClick: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .clickable(enabled = enabled) { onClick() },
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (active) scheme.primaryContainer else scheme.surface,
            disabledContainerColor = if (active) scheme.primaryContainer else scheme.surface
        ),
        border = BorderStroke(
            width = if (active) 2.dp else 1.dp,
            color = if (active) scheme.primary else scheme.outlineVariant
        )
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(2.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(
                    text = option.label,
                    style = MaterialTheme.typography.titleSmall,
                    fontWeight = FontWeight.Bold,
                    color = if (active) scheme.onPrimaryContainer else scheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (option.recommended) {
                    Pill("추천", scheme.primary, scheme.onPrimary)
                }
                if (active) {
                    Pill("선택", scheme.secondaryContainer, scheme.onSecondaryContainer)
                }
            }
            Text(
                text = option.description,
                style = MaterialTheme.typography.labelSmall,
                color = if (active) scheme.onPrimaryContainer.copy(alpha = 0.86f) else scheme.onSurfaceVariant
            )
            if (meta != null) {
                val target = VideoCompressCore.targetSize(meta, option)
                if (target.width > 0 && target.height > 0) {
                    val mbps = option.bitrateTarget / 1_000_000.0
                    val mbpsText = if (mbps == mbps.toLong().toDouble()) "${mbps.toLong()}" else String.format(java.util.Locale.US, "%.1f", mbps)
                    Text(
                        text = "출력 ${DisplayFormat.resolutionLabel(target.width, target.height)} · 영상 ${mbpsText} Mbps",
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (active) scheme.onPrimaryContainer else scheme.primary
                    )
                }
            }
        }
    }
}
