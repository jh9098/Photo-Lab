package com.photolab.personal.ui

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.photolab.personal.PhotoScope
import com.photolab.personal.ScanStage
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.IndexProgress
import com.photolab.personal.data.ReviewGroup

@Composable
fun HomeScreen(
    scope: PhotoScope,
    running: Boolean,
    stage: ScanStage,
    progress: IndexProgress,
    stepDone: Int,
    stepTotal: Int,
    groups: List<ReviewGroup>,
    message: String,
    listNotice: String?,
    archived: Boolean,
    restored: Boolean,
    videoGranted: Boolean,
    videoNotice: String?,
    onRequestPermission: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onStartScan: () -> Unit,
    onCancel: () -> Unit,
    onOpenResults: (String) -> Unit,
    onOpenCategory: () -> Unit,
    onOpenFileDup: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenVideoCompress: () -> Unit,
    onOpenFaceGroup: () -> Unit
) {
    val scroll = rememberScrollState()
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HeroCard(
            scope = scope,
            running = running,
            stage = stage,
            progress = progress,
            groups = groups,
            archived = archived,
            restored = restored,
            message = message,
            onOpenResults = onOpenResults
        )
        if (scope != PhotoScope.FULL) {
            PermissionCard(scope = scope, onRequestPermission = onRequestPermission)
        }
        VideoCard(videoGranted = videoGranted, onRequestVideoPermission = onRequestVideoPermission)
        ScanCard(
            scope = scope,
            running = running,
            stage = stage,
            progress = progress,
            stepDone = stepDone,
            stepTotal = stepTotal,
            groups = groups,
            onStartScan = onStartScan,
            onCancel = onCancel
        )
        QuickToolsCard(
            onOpenCategory = onOpenCategory,
            onOpenFaceGroup = onOpenFaceGroup,
            onOpenFileDup = onOpenFileDup,
            onOpenStorage = onOpenStorage,
            onOpenQuality = onOpenQuality,
            onOpenVideoCompress = onOpenVideoCompress
        )
        if (listNotice != null) NoticeBanner(listNotice, BannerTone.WARNING)
        if (videoNotice != null) NoticeBanner(videoNotice, BannerTone.INFO)
        if (restored) NoticeBanner("백업에서 복원된 결과 · 사진이 바뀌었다면 다시 분석해 주세요", BannerTone.INFO)
        if (archived && !restored) NoticeBanner("이전 분석 기록 · 최신 상태 확인은 재분석 필요", BannerTone.WARNING)
        if (message.isNotBlank()) {
            NoticeBanner(
                text = message,
                tone = if (message.startsWith("분석 실패")) BannerTone.ERROR else BannerTone.INFO
            )
        }
        if (groups.isNotEmpty() && !running) {
            OutlinedButton(
                onClick = { onOpenResults("A") },
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("결과 탭에서 보기", fontWeight = FontWeight.SemiBold)
            }
        }
        FooterNote()
    }
}

@Composable
private fun QuickToolsCard(
    onOpenCategory: () -> Unit,
    onOpenFaceGroup: () -> Unit,
    onOpenFileDup: () -> Unit,
    onOpenStorage: () -> Unit,
    onOpenQuality: () -> Unit,
    onOpenVideoCompress: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = "정리 도구", trailing = { Pill("DEV17", scheme.primaryContainer, scheme.onPrimaryContainer) }) {
        ToolEntry(
            title = "인물 묶기",
            subtitle = "온디바이스 얼굴 인식으로 같은 사람끼리 모아 이름 붙이기",
            badge = "NEW",
            highlight = true,
            onClick = onOpenFaceGroup
        )
        ToolEntry(
            title = "AI 사진 분류",
            subtitle = "온디바이스 · 인물 / 아이 후보 / 풍경 / 음식 / 문서 / 물건",
            onClick = onOpenCategory
        )
        ToolEntry(
            title = "동영상 압축",
            subtitle = "대용량 동영상을 H.265로 압축해 새 파일로 보관",
            onClick = onOpenVideoCompress
        )
        ToolEntry(
            title = "B컷 · 스크린샷",
            subtitle = "흔들린·어두운 사진, 오래된 스크린샷 후보 찾기",
            onClick = onOpenQuality
        )
        ToolEntry(
            title = "용량 리포트",
            subtitle = "월별 용량 차트 · 대용량 TOP 50 · 휴지통 이동 · 동영상 압축",
            onClick = onOpenStorage
        )
        ToolEntry(
            title = "파일 정리 (중복 파일)",
            subtitle = "Download·내장 메모리 전체 중복 파일 한 번에 검사",
            onClick = onOpenFileDup
        )
    }
}

@Composable
private fun ToolEntry(
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    badge: String? = null,
    highlight: Boolean = false
) {
    val scheme = MaterialTheme.colorScheme
    val container = if (highlight) scheme.primaryContainer else scheme.surfaceVariant
    val titleColor = if (highlight) scheme.onPrimaryContainer else scheme.onSurface
    val subColor = if (highlight) scheme.onPrimaryContainer.copy(alpha = 0.82f) else scheme.onSurfaceVariant
    Surface(
        modifier = Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onClick() },
        shape = RoundedCornerShape(16.dp),
        color = container,
        border = if (highlight) BorderStroke(1.dp, scheme.primary.copy(alpha = 0.35f)) else null
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = if (highlight) 12.dp else 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (highlight) {
                Box(
                    modifier = Modifier.size(36.dp).clip(RoundedCornerShape(12.dp)).background(scheme.primary),
                    contentAlignment = Alignment.Center
                ) {
                    Text("✨", fontSize = 17.sp)
                }
            }
            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        color = titleColor,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (badge != null) Pill(badge, scheme.primary, scheme.onPrimary)
                }
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelSmall,
                    color = subColor,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (highlight) Pill("시작", scheme.primary, scheme.onPrimary)
            else Pill("열기", scheme.primaryContainer, scheme.onPrimaryContainer)
        }
    }
}

@Composable
private fun HeroCard(
    scope: PhotoScope,
    running: Boolean,
    stage: ScanStage,
    progress: IndexProgress,
    groups: List<ReviewGroup>,
    archived: Boolean,
    restored: Boolean,
    message: String,
    onOpenResults: (String) -> Unit
) {
    val dark = isSystemInDarkTheme()
    val heroStart = if (dark) Color(0xFF1E355E) else Color(0xFF2E62D9)
    val heroEnd = if (dark) Color(0xFF17324D) else Color(0xFF4C8DF0)
    val onHero = Color.White
    val reclaimable = DisplayFormat.reclaimableBytes(groups)
    val status = homeStatus(running, stage, archived, restored, message)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(28.dp))
            .background(Brush.linearGradient(listOf(heroStart, heroEnd)))
            .padding(20.dp)
    ) {
        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        text = "확보 가능 용량",
                        color = onHero.copy(alpha = 0.80f),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Medium
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = if (groups.isEmpty()) "—" else DisplayFormat.formatBytes(reclaimable),
                        color = onHero,
                        style = MaterialTheme.typography.displaySmall,
                        fontWeight = FontWeight.Black,
                        maxLines = 1
                    )
                    Text(
                        text = "원본 보존 · 직접 선택 기준 · 동영상 포함",
                        color = onHero.copy(alpha = 0.72f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
                Surface(shape = RoundedCornerShape(50), color = Color.White.copy(alpha = 0.16f)) {
                    Text(
                        text = status,
                        color = onHero,
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                HeroMiniStat(
                    label = "수집 사진",
                    value = if (progress.scanned > 0) "${DisplayFormat.countLabel(progress.scanned)}장" else "—",
                    modifier = Modifier.weight(1f),
                    tint = onHero
                )
                HeroMiniStat(
                    label = "정리 후보",
                    value = if (groups.isEmpty()) "—" else "${DisplayFormat.countLabel(groups.sumOf { it.ids.size })}장",
                    modifier = Modifier.weight(1f),
                    tint = onHero
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                // DEV12: 4 tiles (A/B/C/V) fit in a 390dp width.
                listOf("A", "B", "C", "V").forEach { type ->
                    val rows = groups.filter { it.type == type }
                    val enabled = rows.isNotEmpty()
                    Surface(
                        shape = RoundedCornerShape(16.dp),
                        color = Color.White.copy(alpha = if (enabled) 0.14f else 0.07f),
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(16.dp))
                            .clickable(enabled = enabled) { onOpenResults(type) }
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 8.dp),
                            verticalArrangement = Arrangement.spacedBy(1.dp)
                        ) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                Box(
                                    Modifier
                                        .size(6.dp)
                                        .clip(RoundedCornerShape(50))
                                        .background(heroTypeColor(type))
                                )
                                Text(
                                    text = DisplayFormat.typeShortLabel(type),
                                    color = onHero.copy(alpha = 0.86f),
                                    style = MaterialTheme.typography.labelSmall,
                                    fontWeight = FontWeight.SemiBold,
                                    maxLines = 1,
                                    softWrap = false
                                )
                            }
                            Text(
                                text = "${DisplayFormat.countLabel(rows.size)}그룹",
                                color = onHero,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${DisplayFormat.countLabel(rows.sumOf { it.ids.size })}장",
                                color = onHero.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun HeroMiniStat(label: String, value: String, modifier: Modifier = Modifier, tint: Color) {
    Column(modifier) {
        Text(label, color = tint.copy(alpha = 0.72f), style = MaterialTheme.typography.labelSmall)
        Text(value, color = tint, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
    }
}

@Composable
private fun PermissionCard(scope: PhotoScope, onRequestPermission: () -> Unit) {
    SectionCard(title = "사진 접근 권한") {
        Text(
            text = when (scope) {
                PhotoScope.PARTIAL -> "선택한 사진만 접근할 수 있습니다. 모든 사진을 분석하려면 전체 사진 접근 권한을 허용해 주세요."
                else -> "사진 목록을 분석하려면 사진 접근 권한이 필요합니다. 사진은 외부로 전송하지 않습니다."
            },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        FilledTonalButton(
            onClick = onRequestPermission,
            modifier = Modifier.fillMaxWidth().height(50.dp),
            shape = RoundedCornerShape(16.dp)
        ) {
            Text("사진 접근 권한 요청", fontWeight = FontWeight.SemiBold)
        }
    }
}

// DEV12: video duplicate analysis is optional and independent — denying it never blocks photo analysis.
@Composable
private fun VideoCard(videoGranted: Boolean, onRequestVideoPermission: () -> Unit) {
    val scheme = MaterialTheme.colorScheme
    SectionCard(title = "동영상 중복 함께 분석") {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Pill(
                text = if (videoGranted) "켜짐" else "꺼짐",
                container = if (videoGranted) scheme.secondaryContainer else scheme.surfaceVariant,
                content = if (videoGranted) scheme.onSecondaryContainer else scheme.onSurfaceVariant
            )
            Text(
                text = if (videoGranted) "동영상 접근 권한 허용됨 · 분석할 때 같은 동영상 중복도 함께 찾습니다"
                else "동영상 접근 권한을 허용하면 같은 동영상 중복도 찾습니다",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
        }
        if (!videoGranted) {
            Text(
                text = "허용하지 않아도 사진 분석은 그대로 정상 동작합니다.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
            FilledTonalButton(
                onClick = onRequestVideoPermission,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("동영상 접근 권한 허용", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

@Composable
private fun ScanCard(
    scope: PhotoScope,
    running: Boolean,
    stage: ScanStage,
    progress: IndexProgress,
    stepDone: Int,
    stepTotal: Int,
    groups: List<ReviewGroup>,
    onStartScan: () -> Unit,
    onCancel: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    SectionCard {
        if (running) {
            val label = when (stage) {
                ScanStage.INDEXING -> "사진 목록 수집 중"
                ScanStage.HASHING -> "완전 중복 해시 검사 중"
                ScanStage.PREPARING_VISUAL -> "유사 분석 준비 중"
                ScanStage.VISUAL -> "유사 사진 분석 중"
                ScanStage.VIDEO -> "동영상 중복 검사 중"
                else -> "분석 중"
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.5.dp, color = scheme.primary)
                Text(label, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            }
            when (stage) {
                ScanStage.INDEXING -> {
                    IndeterminateBar()
                    Text(
                        "수집 ${DisplayFormat.countLabel(progress.scanned)}장 · 헤더 확인 ${DisplayFormat.countLabel(progress.valid)}장 · 오류 ${progress.errors}장 · 재사용 ${progress.reused}장",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                ScanStage.HASHING -> {
                    val total = stepTotal.coerceAtLeast(0)
                    if (total > 0) DeterminateBar(stepDone.toFloat() / total.toFloat()) else IndeterminateBar()
                    Text(
                        "해시 검사 ${DisplayFormat.countLabel(stepDone)} / ${DisplayFormat.countLabel(total)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        "사진 ${DisplayFormat.countLabel(progress.scanned)}장 · 헤더 오류 ${progress.errors}장",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                ScanStage.PREPARING_VISUAL -> {
                    IndeterminateBar()
                    Text(
                        "유사 사진 분석을 준비하는 중입니다",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onSurfaceVariant
                    )
                }
                ScanStage.VISUAL -> {
                    val total = stepTotal.coerceAtLeast(0)
                    if (total > 0) DeterminateBar(stepDone.toFloat() / total.toFloat()) else IndeterminateBar()
                    Text(
                        "유사 분석 ${DisplayFormat.countLabel(stepDone)} / ${DisplayFormat.countLabel(total)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                ScanStage.VIDEO -> {
                    val total = stepTotal.coerceAtLeast(0)
                    if (total > 0) DeterminateBar(stepDone.toFloat() / total.toFloat()) else IndeterminateBar()
                    Text(
                        "동영상 검사 ${DisplayFormat.countLabel(stepDone)} / ${DisplayFormat.countLabel(total)}",
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
                else -> IndeterminateBar()
            }
            OutlinedButton(
                onClick = onCancel,
                modifier = Modifier.fillMaxWidth().height(54.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(8.dp))
                Text("중단", fontWeight = FontWeight.SemiBold)
            }
        } else {
            val hasGroups = groups.isNotEmpty()
            Button(
                onClick = onStartScan,
                enabled = scope != PhotoScope.DENIED,
                modifier = Modifier.fillMaxWidth().height(56.dp),
                shape = RoundedCornerShape(18.dp)
            ) {
                Icon(
                    imageVector = if (hasGroups) Icons.Rounded.Refresh else Icons.Rounded.PlayArrow,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    text = if (hasGroups) "다시 분석" else "사진 목록 분석",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
            if (progress.complete || hasGroups) {
                Text(
                    "사진 ${DisplayFormat.countLabel(progress.scanned)}장 · 헤더 확인 ${DisplayFormat.countLabel(progress.valid)}장 · 오류 ${progress.errors}장 · 재사용 ${progress.reused}장",
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = scheme.onSurfaceVariant,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when (scope) {
                        PhotoScope.FULL -> "기기 안에서만 분석하며 원본은 바꾸지 않습니다"
                        PhotoScope.PARTIAL -> "선택한 사진만 분석합니다 · 전체 분석은 모든 사진 접근 권한이 필요합니다"
                        PhotoScope.DENIED -> "사진 접근 권한을 허용하면 분석을 시작할 수 있습니다"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = scheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun IndeterminateBar() {
    LinearProgressIndicator(
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
    )
}

@Composable
private fun DeterminateBar(fraction: Float) {
    LinearProgressIndicator(
        progress = { fraction.coerceIn(0f, 1f) },
        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
        color = MaterialTheme.colorScheme.primary,
        trackColor = MaterialTheme.colorScheme.surfaceVariant
    )
}

@Composable
private fun FooterNote() {
    Row(
        modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally)
    ) {
        Icon(
            Icons.Rounded.Lock,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f),
            modifier = Modifier.size(13.dp)
        )
        Text(
            text = "원본 보호 · 휴지통 이동은 사용자 승인 후 · 인터넷 권한 없음",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.8f)
        )
    }
}

private fun homeStatus(running: Boolean, stage: ScanStage, archived: Boolean, restored: Boolean, message: String): String = when {
    running -> "분석 중"
    stage == ScanStage.DONE -> "분석 완료"
    stage == ScanStage.FAILED -> "분석 실패"
    stage == ScanStage.CANCELLED -> "중단됨"
    restored -> "복원됨"
    archived -> "이전 기록"
    else -> "대기 중"
}
