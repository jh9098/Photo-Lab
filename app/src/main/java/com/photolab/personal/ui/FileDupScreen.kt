package com.photolab.personal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.RadioButton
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.FileDupCore
import com.photolab.personal.data.FileDupGroup
import com.photolab.personal.data.FileEntry

// DEV13: duplicate regular files found in a user-picked SAF folder.
// Nothing is deleted from here directly: every deletion goes through two explicit warning dialogs and
// only the checkboxes the user ticked (default: none, and the kept file can never be checked).
@Composable
fun FileDupScreen(
    scanning: Boolean,
    scannedFiles: Int,
    hashDone: Int,
    hashTotal: Int,
    groups: List<FileDupGroup>,
    keepMap: Map<String, String>,
    checked: Set<String>,
    scannedOnce: Boolean,
    notice: String?,
    noticeTone: BannerTone,
    onBack: () -> Unit,
    onPickFolder: () -> Unit,
    onCancelScan: () -> Unit,
    onSetKeep: (FileDupGroup, String) -> Unit,
    onToggleCheck: (FileDupGroup, String) -> Unit,
    onDeleteConfirmed: (List<String>) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    var confirmStep by remember { mutableStateOf(0) } // 0 none, 1 warning, 2 final confirm
    val keepOf: (FileDupGroup) -> String = { FileDupCore.keepUri(it, keepMap) }
    val toDelete = FileDupCore.checkedToDelete(groups, keepOf, checked)
    val deleteBytes = toDelete.sumOf { it.bytes }

    Column(modifier = Modifier.fillMaxSize()) {
        ToolHeader(
            title = "파일 정리",
            subtitle = "폴더를 골라 중복 일반 파일 찾기 · 저장소 권한 불필요",
            onBack = onBack
        )
        LazyColumn(
            modifier = Modifier.weight(1f).fillMaxWidth().padding(horizontal = 20.dp),
            contentPadding = PaddingValues(top = 4.dp, bottom = 28.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item {
                SectionCard(title = "폴더 선택") {
                    Text(
                        text = "파일 앱에서 폴더(예: Download, Documents)를 고르면 그 안의 모든 하위 폴더를 탐색해 이름·크기·내용(SHA-256)이 같은 파일을 찾습니다.",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                    if (scanning) {
                        val total = hashTotal.coerceAtLeast(0)
                        if (total > 0) {
                            LinearProgressIndicator(
                                progress = { (hashDone.toFloat() / total.toFloat()).coerceIn(0f, 1f) },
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
                            text = "파일 ${DisplayFormat.countLabel(scannedFiles)}개 스캔" +
                                if (total > 0) " · 해시 ${DisplayFormat.countLabel(hashDone)} / ${DisplayFormat.countLabel(total)}" else "",
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.SemiBold,
                            color = scheme.onSurface
                        )
                        OutlinedButton(
                            onClick = onCancelScan,
                            modifier = Modifier.fillMaxWidth().height(46.dp),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            Text("탐색 중단", fontWeight = FontWeight.SemiBold)
                        }
                    } else {
                        FilledTonalButton(
                            onClick = onPickFolder,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(16.dp)
                        ) {
                            Text(if (scannedOnce) "다른 폴더 선택해 다시 찾기" else "폴더 선택해 중복 찾기", fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            if (notice != null) {
                item { NoticeBanner(notice, noticeTone) }
            }
            if (groups.isNotEmpty()) {
                item {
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
                                text = "중복 ${DisplayFormat.countLabel(groups.size)}그룹 · ${DisplayFormat.countLabel(groups.sumOf { it.members.size })}개 파일",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "확보 가능 ${DisplayFormat.formatBytes(FileDupCore.reclaimableBytes(groups, keepOf))} · 보존 1개씩 남김 기준",
                                style = MaterialTheme.typography.bodySmall,
                                color = scheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(
                                text = "보존할 파일은 라디오, 지울 파일은 오른쪽 체크박스로 고르세요 (기본 미선택)",
                                style = MaterialTheme.typography.labelSmall,
                                color = scheme.onSurfaceVariant
                            )
                        }
                    }
                }
                item {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Button(
                            onClick = { if (toDelete.isNotEmpty()) confirmStep = 1 },
                            enabled = toDelete.isNotEmpty() && !scanning,
                            modifier = Modifier.fillMaxWidth().height(50.dp),
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = scheme.error,
                                contentColor = scheme.onError,
                                disabledContainerColor = scheme.surfaceVariant,
                                disabledContentColor = scheme.onSurfaceVariant
                            )
                        ) {
                            Text(
                                text = if (toDelete.isEmpty()) "지울 파일을 체크하세요"
                                else "선택한 ${DisplayFormat.countLabel(toDelete.size)}개 삭제 (${DisplayFormat.formatBytes(deleteBytes)})",
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        Text(
                            text = "일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다 · 확인 다이얼로그를 거쳐야만 삭제됩니다",
                            style = MaterialTheme.typography.labelSmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
                items(groups, key = { it.key }) { group ->
                    FileDupGroupCard(
                        group = group,
                        keepUri = keepOf(group),
                        checked = checked,
                        onSetKeep = { uri -> onSetKeep(group, uri) },
                        onToggleCheck = { uri -> onToggleCheck(group, uri) }
                    )
                }
            } else if (scannedOnce && !scanning) {
                item {
                    SectionCard(title = "결과 없음") {
                        Text(
                            text = "고른 폴더 안에 내용이 같은 중복 파일이 없습니다.",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }

    if (confirmStep > 0 && toDelete.isNotEmpty()) {
        val preview = toDelete.take(5).joinToString("\n") { "${it.name} · ${DisplayFormat.formatBytes(it.bytes)}" }
        val more = if (toDelete.size > 5) "\n… 외 ${toDelete.size - 5}개" else ""
        AlertDialog(
            onDismissRequest = { confirmStep = 0 },
            title = { Text(if (confirmStep == 1) "일반 파일 삭제 경고" else "정말 삭제할까요?") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = if (confirmStep == 1)
                            "일반 파일은 휴지통을 거치지 않고 바로 삭제됩니다. 한 번 삭제하면 휴대폰 파일 앱에서도 복구할 수 없습니다."
                        else
                            "마지막 확인입니다. 아래 ${toDelete.size}개 파일이 영구 삭제됩니다. 이 작업은 되돌릴 수 없습니다.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text(
                        text = "선택한 ${DisplayFormat.countLabel(toDelete.size)}개 · ${DisplayFormat.formatBytes(deleteBytes)}",
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.Bold,
                        color = scheme.error
                    )
                    Text(
                        text = preview + more,
                        style = MaterialTheme.typography.labelSmall,
                        color = scheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (confirmStep == 1) {
                        confirmStep = 2
                    } else {
                        confirmStep = 0
                        onDeleteConfirmed(toDelete.map { it.uri })
                    }
                }) {
                    Text(
                        text = if (confirmStep == 1) "계속" else "${toDelete.size}개 삭제 실행",
                        color = scheme.error,
                        fontWeight = FontWeight.Bold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmStep = 0 }) { Text("취소") }
            }
        )
    }
}

@Composable
private fun FileDupGroupCard(
    group: FileDupGroup,
    keepUri: String,
    checked: Set<String>,
    onSetKeep: (String) -> Unit,
    onToggleCheck: (String) -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    val reclaim = group.members.filter { it.uri != keepUri }.sumOf { it.bytes }
    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = scheme.surface),
        border = BorderStroke(1.dp, scheme.outlineVariant)
    ) {
        Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Pill("${group.members.size}개 중복", scheme.primaryContainer, scheme.onPrimaryContainer)
                Pill(DisplayFormat.formatBytes(group.members.first().bytes), scheme.surfaceVariant, scheme.onSurfaceVariant)
                Spacer(Modifier.weight(1f))
                Text(
                    text = "확보 ${DisplayFormat.formatBytes(reclaim)}",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.primary,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1
                )
            }
            group.members.forEach { member ->
                val isKeep = member.uri == keepUri
                FileDupRow(
                    entry = member,
                    isKeep = isKeep,
                    checked = member.uri in checked && !isKeep,
                    onSetKeep = { onSetKeep(member.uri) },
                    onToggleCheck = { if (!isKeep) onToggleCheck(member.uri) }
                )
            }
        }
    }
}

@Composable
private fun FileDupRow(
    entry: FileEntry,
    isKeep: Boolean,
    checked: Boolean,
    onSetKeep: () -> Unit,
    onToggleCheck: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Row(verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected = isKeep, onClick = onSetKeep)
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(5.dp)) {
                Text(
                    text = entry.name,
                    style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (entry.extension.isNotEmpty()) {
                    Pill(entry.extension, scheme.surfaceVariant, scheme.onSurfaceVariant)
                }
                if (isKeep) {
                    Pill("보존", scheme.secondaryContainer, scheme.onSecondaryContainer)
                }
            }
            Text(
                text = entry.relativePath.ifEmpty { "/" },
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = "${DisplayFormat.formatBytes(entry.bytes)} · ${DisplayFormat.formatDateTime(entry.modifiedAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant,
                maxLines = 1
            )
        }
        Checkbox(
            checked = checked,
            enabled = !isKeep,
            onCheckedChange = { onToggleCheck() }
        )
    }
}
