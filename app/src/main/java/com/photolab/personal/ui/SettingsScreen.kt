package com.photolab.personal.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.photolab.personal.AppInfo
import com.photolab.personal.PhotoScope
import com.photolab.personal.data.DisplayFormat
import com.photolab.personal.data.IndexProgress
import com.photolab.personal.data.ReviewGroup

@Composable
fun SettingsScreen(
    scope: PhotoScope,
    running: Boolean,
    groups: List<ReviewGroup>,
    progress: IndexProgress,
    exactErrors: Int,
    visualErrors: Int,
    truncated: Boolean,
    backupMessage: String?,
    backupOk: Boolean,
    trashMessage: String?,
    trashTone: BannerTone,
    videoGranted: Boolean,
    videoErrors: Int,
    onRequestPermission: () -> Unit,
    onRequestVideoPermission: () -> Unit,
    onOpenSystemSettings: () -> Unit,
    onExport: () -> Unit,
    onImport: () -> Unit,
    onClear: () -> Unit
) {
    val scheme = MaterialTheme.colorScheme
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp)
            .padding(top = 4.dp, bottom = 28.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        SectionCard(title = "권한 · 보호") {
            InfoRow(
                label = "권한 상태",
                value = scopeLabel(scope),
                valueColor = scopeColor(scope)
            )
            InfoRow("원본 보호", "앱 임의·영구 삭제 없음")
            InfoRow("휴지통 이동", "사용자 승인 후 · 30일 내 복구 가능")
            InfoRow("동영상 중복", if (videoGranted) "허용됨 · 사진과 함께 분석" else "꺼짐 · 사진만 분석")
            InfoRow("네트워크", "인터넷 권한 없음")
            if (scope != PhotoScope.FULL) {
                FilledTonalButton(
                    onClick = onRequestPermission,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("사진 접근 권한 요청", fontWeight = FontWeight.SemiBold)
                }
            }
            if (!videoGranted) {
                FilledTonalButton(
                    onClick = onRequestVideoPermission,
                    modifier = Modifier.fillMaxWidth().height(48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Text("동영상 접근 권한 허용", fontWeight = FontWeight.SemiBold)
                }
            }
            OutlinedButton(
                onClick = onOpenSystemSettings,
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("시스템 권한 설정", fontWeight = FontWeight.SemiBold)
            }
        }

        SectionCard(title = "분류 백업 & 복원") {
            Text(
                text = "분석 결과와 보존 선택, 유사 사진 삭제 체크, 동영상 중복 결과를 JSON 파일로 저장합니다. 앱을 다시 설치해도 재분석 없이 결과 탭에서 이어서 볼 수 있습니다.",
                style = MaterialTheme.typography.bodySmall,
                color = scheme.onSurfaceVariant
            )
            Text(
                text = "현재 결과: ${DisplayFormat.countLabel(groups.size)}그룹 · ${DisplayFormat.countLabel(groups.sumOf { it.ids.size })}장",
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.SemiBold,
                color = scheme.primary
            )
            Button(
                onClick = onExport,
                enabled = groups.isNotEmpty() && !running,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("결과·선택 내보내기 (JSON)", fontWeight = FontWeight.Bold)
            }
            OutlinedButton(
                onClick = onImport,
                enabled = !running,
                modifier = Modifier.fillMaxWidth().height(52.dp),
                shape = RoundedCornerShape(16.dp)
            ) {
                Text("백업 불러오기 (JSON)", fontWeight = FontWeight.SemiBold)
            }
            if (backupMessage != null) {
                NoticeBanner(backupMessage, if (backupOk) BannerTone.SUCCESS else BannerTone.ERROR)
            }
            if (trashMessage != null) {
                NoticeBanner(trashMessage, trashTone)
            }
            Text(
                text = "선택한 위치(내 파일·다운로드 등)에 저장되며 추가 저장소 권한은 필요하지 않습니다.",
                style = MaterialTheme.typography.labelSmall,
                color = scheme.onSurfaceVariant
            )
        }

        SectionCard(title = "앱 정보") {
            InfoRow("버전", "v${AppInfo.VERSION_NAME} (${AppInfo.VERSION_CODE})")
            InfoRow("분석 오류", "헤더 ${progress.errors} · 해시 $exactErrors · 시각 $visualErrors · 동영상 $videoErrors")
            if (truncated) {
                NoticeBanner("후보 한도 초과: 유사 결과가 일부 누락되었을 수 있습니다", BannerTone.WARNING)
            }
            OutlinedButton(
                onClick = onClear,
                enabled = !running && groups.isNotEmpty(),
                modifier = Modifier.fillMaxWidth().height(48.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = scheme.error)
            ) {
                Text("저장된 검토 기록 초기화", fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

private fun scopeLabel(scope: PhotoScope): String = when (scope) {
    PhotoScope.FULL -> "전체 사진 접근 허용"
    PhotoScope.PARTIAL -> "선택한 사진만 접근 가능"
    PhotoScope.DENIED -> "권한 없음"
}

@Composable
private fun scopeColor(scope: PhotoScope): Color = when (scope) {
    PhotoScope.FULL -> MaterialTheme.colorScheme.secondary
    PhotoScope.PARTIAL -> MaterialTheme.colorScheme.tertiary
    PhotoScope.DENIED -> MaterialTheme.colorScheme.error
}
