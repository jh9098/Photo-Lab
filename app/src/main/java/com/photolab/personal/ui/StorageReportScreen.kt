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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.StorageItem
import com.photolab.personal.data.StorageStatsCore

// DEV13: monthly storage chart + largest 50 files, with checkbox selection that goes through the same
// OS trash request (MediaStore.createTrashRequest, restorable for 30 days) as the review tab.
@Composable
fun StorageReportScreen(
    loading: Boolean,
    items: List<StorageItem>,
    selected: Set<String>,
    notice: String?,
    noticeTone: BannerTone,
    trashMessage: String?,
    trashTone: BannerTone,
    onBack: () -> Unit,
    onReload: () -> Unit,
    onToggle: (String) -> Unit,
    onSelectAll: (List<String>) -> Unit,
    onClearSelection: () -> Unit,
    onTrash: (List<String>) -> Unit,
    onCompressVideo: (String) -> Unit,
    onOpenVideoCompress: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val top = remember(items) { StorageStatsCore.buildTopLarge(items, StorageStatsCore.TOP_LIMIT) }
    val monthly = remember(items) { StorageStatsCore.buildMonthlyStats(items) }
    val maxMonth = remember(monthly) { StorageStatsCore.maxMonthBytes(monthly) }
    val totalBytes = remember(items) { StorageStatsCore.totalBytes(items) }
    val photoCount = remember(items) { items.count { !it.isVideo } }
    val videoCount = remember(items) { items.count { it.isVideo } }
    val selectedBytes = remember(items, selected) { items.filter { it.key in selected }.sumOf { it.bytes } }
    val monthsShown = monthly.take(18)

    Column(modifier = Modifier.fillMaxSize()) {
        ToolHeader(
            title = "용량 리포트",
            subtitle = "월별 사용량 · 대용량 TOP ${StorageStatsCore.TOP_LIMIT}",
            onBack = onBack
        )
        if (loading) {
            Column(
                modifier = Modifier.fillMaxSize().padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp, color = scheme.primary)
                Spacer(Modifier.height(12.dp))
                Text("사진·동영상 용량을 계산하는 중입니다", style = MaterialTheme.typography.bodyMedium, color = scheme.onSurfaceVariant)
            }
        } else {
            LazyColumn(
                modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
                contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (notice != null) item { NoticeBanner(notice, noticeTone) }
                if (trashMessage != null) item { NoticeBanner(trashMessage, trashTone) }
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(22.dp),
                        color = scheme.surface,
                        border = BorderStroke(1.dp, scheme.outlineVariant)
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Text(
                                text = "사진·동영상 합계",
                                style = MaterialTheme.typography.labelMedium,
                                color = scheme.onSurfaceVariant
                            )
                            Text(
                                text = DisplayFormat.formatBytes(totalBytes),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Black,
                                maxLines = 1
                            )
                            Text(
                                text = "사진 ${DisplayFormat.countLabel(photoCount)}장 · 동영상 ${DisplayFormat.countLabel(videoCount)}개",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onReload,
                                modifier = Modifier.fillMaxWidth().height(44.dp),
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("새로고침", fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
                item {
                    SectionCard(title = "월별 용량") {
                        if (monthsShown.isEmpty()) {
                            Text(
                                text = "표시할 사진이 없습니다. 사진 접근 권한을 허용해 주세요.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        } else {
                            monthsShown.forEach { stat ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    Text(
                                        text = StorageStatsCore.monthLabel(stat.month),
                                        style = MaterialTheme.typography.labelSmall,
                                        fontWeight = FontWeight.SemiBold,
                                        color = scheme.onSurfaceVariant,
                                        maxLines = 1,
                                        modifier = Modifier.width(54.dp)
                                    )
                                    Box(
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(10.dp)
                                            .clip(RoundedCornerShape(50))
                                            .background(scheme.surfaceVariant)
                                    ) {
                                        Box(
                                            modifier = Modifier
                                                .fillMaxWidth(StorageStatsCore.barFraction(stat.bytes, maxMonth))
                                                .fillMaxHeight()
                                                .clip(RoundedCornerShape(50))
                                                .background(scheme.primary)
                                        )
                                    }
                                    Column(
                                        modifier = Modifier.width(84.dp),
                                        horizontalAlignment = Alignment.End
                                    ) {
                                        Text(
                                            text = DisplayFormat.formatBytes(stat.bytes),
                                            style = MaterialTheme.typography.labelSmall,
                                            fontWeight = FontWeight.SemiBold,
                                            maxLines = 1
                                        )
                                        Text(
                                            text = "${DisplayFormat.countLabel(stat.count)}장",
                                            style = MaterialTheme.typography.labelSmall,
                                            color = scheme.onSurfaceVariant,
                                            maxLines = 1
                                        )
                                    }
                                }
                            }
                            if (monthly.size > monthsShown.size) {
                                Text(
                                    text = "최근 18개월 표시 · 전체 ${monthly.size}개월",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = scheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(
                            text = "대용량 TOP ${top.size}",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        // DEV16: one-tap select of the whole TOP list / clear every checked item.
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            OutlinedButton(
                                onClick = { onSelectAll(top.map { it.key }) },
                                enabled = top.isNotEmpty(),
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text(
                                    text = "전체 선택 (${DisplayFormat.countLabel(top.size)})",
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            OutlinedButton(
                                onClick = onClearSelection,
                                enabled = selected.isNotEmpty(),
                                modifier = Modifier.weight(1f).height(42.dp),
                                shape = RoundedCornerShape(14.dp),
                                contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                            ) {
                                Text("선택 해제", fontWeight = FontWeight.SemiBold, maxLines = 1)
                            }
                        }
                        Text(
                            text = "전체 선택은 대용량 TOP ${top.size}만 체크합니다 (기본 0개)",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        Button(
                            onClick = { onTrash(selected.toList()) },
                            enabled = selected.isNotEmpty(),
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
                                text = if (selected.isEmpty()) "지울 항목을 체크하세요"
                                else "선택한 ${DisplayFormat.countLabel(selected.size)}개 휴지통 이동 (${DisplayFormat.formatBytes(selectedBytes)})",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "사진·동영상 휴지통 이동은 OS 확인창을 거치며 30일 내 복구할 수 있습니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                        // DEV16: large videos can be compressed into a NEW file (original is only read here).
                        FilledTonalButton(
                            onClick = onOpenVideoCompress,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("동영상 압축 · 대용량 동영상 절약 보관", fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            text = "동영상은 H.265로 압축해 Movies/PhotoLabCompressed/에 새 파일로 저장합니다 · 원본은 덮어쓰지 않습니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                itemsIndexed(top, key = { _, item -> item.key }) { index, item ->
                    StorageRow(
                        rank = index + 1,
                        item = item,
                        checked = item.key in selected,
                        onToggle = { onToggle(item.key) },
                        onCompress = if (item.isVideo) ({ onCompressVideo(item.key) }) else null
                    )
                }
            }
        }
    }
}

@Composable
private fun StorageRow(
    rank: Int,
    item: StorageItem,
    checked: Boolean,
    onToggle: () -> Unit,
    onCompress: (() -> Unit)? = null
) {
    val scheme = MaterialTheme.colorScheme
    Card(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).clickable { onToggle() },
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                text = "$rank",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = scheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.width(22.dp)
            )
            PhotoPreview(
                id = item.id,
                sizePx = 96,
                modifier = Modifier.size(52.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop,
                isVideo = item.isVideo
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        text = item.name.ifBlank { "이름 없는 파일" },
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (item.isVideo) Pill("동영상", scheme.secondaryContainer, scheme.onSecondaryContainer)
                    if (onCompress != null) {
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = scheme.primaryContainer,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { onCompress() }
                        ) {
                            Text(
                                text = "압축",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = scheme.onPrimaryContainer,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 3.dp)
                            )
                        }
                    }
                }
                Text(
                    text = "${DisplayFormat.formatBytes(item.bytes)} · ${DisplayFormat.formatDate(item.takenAt)}",
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold,
                    color = scheme.primary,
                    maxLines = 1
                )
                Text(
                    text = DisplayFormat.folderLabel(item.relativePath),
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}
