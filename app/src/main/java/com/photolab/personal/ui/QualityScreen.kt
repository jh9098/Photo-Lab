package com.photolab.personal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.QualityCore
import com.photolab.personal.data.QualityFilter
import com.photolab.personal.data.QualityItem

// DEV13: "B-cut" candidates (blurry / dark) and old screenshots. Candidates are heuristic only and
// every item starts unchecked; only what the user ticks goes to the OS trash request (restorable 30 days).
@Composable
fun QualityScreen(
    hasPhotoAccess: Boolean,
    running: Boolean,
    done: Int,
    total: Int,
    photos: List<QualityItem>,
    analyzed: Boolean,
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
    val scheme = MaterialTheme.colorScheme
    var filter by remember { mutableStateOf(QualityFilter.BLUR) }
    val nowMs = remember(photos) { System.currentTimeMillis() }
    val filtered = remember(photos, filter, nowMs) { QualityCore.filter(photos, filter, nowMs) }
    val counts = remember(photos, nowMs) {
        QualityFilter.values().associateWith { QualityCore.filter(photos, it, nowMs).size }
    }
    val selectedBytes = remember(photos, selected) { photos.filter { it.key in selected }.sumOf { it.bytes } }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolHeader(
            title = "B컷 · 스크린샷",
            subtitle = "흔들린·어두운 사진, 오래된 스크린샷 정리",
            onBack = onBack
        )
        Column(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            NoticeBanner(QualityCore.DISCLAIMER, BannerTone.INFO)
            if (notice != null) NoticeBanner(notice, BannerTone.INFO)
            if (trashMessage != null) NoticeBanner(trashMessage, trashTone)
            if (running) {
                val t = total.coerceAtLeast(0)
                if (t > 0) {
                    LinearProgressIndicator(
                        progress = { (done.toFloat() / t.toFloat()).coerceIn(0f, 1f) },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant
                    )
                } else {
                    LinearProgressIndicator(
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = scheme.primary,
                        trackColor = scheme.surfaceVariant
                    )
                }
                Text(
                    text = "사진 분석 ${DisplayFormat.countLabel(done)} / ${DisplayFormat.countLabel(t)}",
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold
                )
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("분석 중단", fontWeight = FontWeight.SemiBold)
                }
            } else if (!hasPhotoAccess) {
                Text(
                    text = "사진 접근 권한을 허용하면 선명도·밝기 분석을 시작할 수 있습니다.",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
                FilledTonalButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth().height(46.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("사진 접근 권한 요청", fontWeight = FontWeight.SemiBold)
                }
            } else {
                FilledTonalButton(
                    onClick = onStart,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text(if (analyzed) "다시 분석" else "B컷 분석 시작", fontWeight = FontWeight.SemiBold)
                }
            }
            if (analyzed && !running) {
                Row(
                    modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    QualityFilter.values().forEach { f ->
                        val active = f == filter
                        Surface(
                            shape = RoundedCornerShape(50),
                            color = if (active) scheme.primary else scheme.surfaceVariant,
                            modifier = Modifier.clip(RoundedCornerShape(50)).clickable { filter = f }
                        ) {
                            Text(
                                text = "${f.label} ${counts[f] ?: 0}",
                                style = MaterialTheme.typography.labelMedium,
                                fontWeight = if (active) FontWeight.Bold else FontWeight.Medium,
                                color = if (active) scheme.onPrimary else scheme.onSurfaceVariant,
                                maxLines = 1,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                    }
                }
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    // DEV16: select the whole current filter list (or clear every checked photo) in one tap.
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        OutlinedButton(
                            onClick = { onSelectAll(filtered.map { it.key }) },
                            enabled = filtered.isNotEmpty(),
                            modifier = Modifier.weight(1f).height(42.dp),
                            shape = RoundedCornerShape(14.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 0.dp)
                        ) {
                            Text(
                                text = "전체 선택 (${DisplayFormat.countLabel(filtered.size)})",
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
                        text = "전체 선택은 지금 필터에 보이는 후보만 체크합니다 · 체크한 사진만 휴지통으로 이동합니다 (기본 0장)",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                    Button(
                        onClick = { onTrash(selected.toList()) },
                        enabled = selected.isNotEmpty(),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                        shape = RoundedCornerShape(16.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = scheme.tertiary,
                            contentColor = scheme.onTertiary,
                            disabledContainerColor = scheme.surfaceVariant,
                            disabledContentColor = scheme.onSurfaceVariant
                        )
                    ) {
                        Text(
                            text = if (selected.isEmpty()) "정리할 사진을 체크하세요"
                            else "선택한 ${DisplayFormat.countLabel(selected.size)}장 휴지통 이동 (${DisplayFormat.formatBytes(selectedBytes)})",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    Text(
                        text = "휴지통 이동은 OS 확인창을 거치며 30일 내 복구할 수 있습니다",
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            }
        }
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 10.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (analyzed && !running) {
                if (filtered.isEmpty()) {
                    item {
                        SectionCard {
                            Text(
                                text = "이 기준에 해당하는 사진이 없습니다.",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                } else {
                    items(filtered, key = { it.key }) { item ->
                        QualityRow(
                            item = item,
                            checked = item.key in selected,
                            onToggle = { onToggle(item.key) }
                        )
                    }
                }
            } else if (!running && !analyzed) {
                item {
                    SectionCard(title = "어떻게 찾나요?") {
                        Text(
                            text = "기기 안에서 사진을 작은 흑백 격자(64×64)로 줄여 선명도(라플라시안 분산)와 평균 밝기를 계산합니다. 인터넷·AI 모델 없이 순수 Android API만 사용하며 원본은 바꾸지 않습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun QualityRow(
    item: QualityItem,
    checked: Boolean,
    onToggle: () -> Unit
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
            PhotoPreview(
                id = item.id,
                sizePx = 96,
                modifier = Modifier.size(58.dp).clip(RoundedCornerShape(12.dp)),
                contentScale = ContentScale.Crop
            )
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    if (item.blurry) Pill("흐림 의심", scheme.tertiaryContainer, scheme.onTertiaryContainer)
                    if (item.dark) Pill("어두움", scheme.errorContainer, scheme.onErrorContainer)
                    if (QualityCore.looksLikeScreenshot(item.relativePath, item.name)) {
                        Pill("스크린샷", scheme.surfaceVariant, scheme.onSurfaceVariant)
                    }
                }
                Text(
                    text = item.name.ifBlank { "이름 없는 사진" },
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${DisplayFormat.formatBytes(item.bytes)} · ${DisplayFormat.formatDate(item.modifiedAt)} · ${DisplayFormat.folderLabel(item.relativePath)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "선명도 ${"%.0f".format(item.sharpness)} · 밝기 ${"%.0f".format(item.brightness)}",
                    style = MaterialTheme.typography.labelSmall,
                    color = scheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Checkbox(checked = checked, onCheckedChange = { onToggle() })
        }
    }
}
