package com.photolab.personal.data

// Pure boundary rules for MediaStore collection changes observed during a scan. Kept free of Android types so JVM tests cover it.
//
// MediaStore.getGeneration() ticks for ANY media change on the device (new screenshot, KakaoTalk image, audio,
// download, gallery metadata edit), so a generation-only change during a long analysis must NOT discard the whole
// result. Individual files are re-verified per item instead (size/date_modified/generation_modified/generation_added
// in ExactAnalyzer, decode failures skipped per image in VisualAnalyzer). Only a change of the volume list itself
// (SD card / volume attached or detached) aborts the scan.
object CollectionChangePolicy {
    enum class Status { UNCHANGED, PARTIAL_CHANGE, VOLUMES_CHANGED }

    const val PARTIAL_CHANGE_NOTICE = "분석 중 사진 목록이 일부 변경됨 · 변경된 항목은 제외됨 · 필요 시 재분석"

    fun evaluate(
        initialVolumes: Collection<String>,
        currentVolumes: Collection<String>,
        initialVersions: Map<String, String>,
        currentVersions: Map<String, String>,
        initialGenerations: Map<String, Long>,
        currentGenerations: Map<String, Long>,
    ): Status {
        if (initialVolumes.toSet() != currentVolumes.toSet()) return Status.VOLUMES_CHANGED
        if (initialVersions != currentVersions || initialGenerations != currentGenerations) return Status.PARTIAL_CHANGE
        return Status.UNCHANGED
    }

    fun mustAbort(status: Status): Boolean = status == Status.VOLUMES_CHANGED

    fun notice(indexChanged: Boolean, exactChanged: Boolean, visualChanged: Boolean): String? =
        if (indexChanged || exactChanged || visualChanged) PARTIAL_CHANGE_NOTICE else null
}
