package com.photolab.personal.data

data class TrashBatch(val ids: List<String>, val remaining: Int, val limit: Int)

// Active auto-continuation queue: one user press drives every remaining batch, each batch behind its own OS
// confirmation dialog. completedIds were already approved by the user, activeIds are in the current OS
// dialog, pendingIds wait for the next dialog.
data class TrashQueueState(
    val total: Int,
    val limit: Int,
    val batchesDone: Int,
    val completedIds: List<String>,
    val activeIds: List<String>,
    val pendingIds: List<String>
) {
    val batchesTotal: Int get() = TrashPolicy.batchCount(total, limit)
    val isLastBatch: Boolean get() = pendingIds.isEmpty()
    val remainingCount: Int get() = total - completedIds.size
}

// Pure rules for the safe, user-approved trash flow (MediaStore.createTrashRequest).
// The app never permanently deletes: the OS shows its own confirmation dialog and moves the files to the
// system trash, where they can be restored for 30 days. Kept free of Android types so JVM tests cover it.
object TrashPolicy {
    const val MAX_PER_REQUEST = 100
    const val MIN_SDK = 30
    const val CHECK_ONLY_SIMILAR = "C"
    const val LOCKED_API_MESSAGE = "휴지통 이동은 Android 11 이상에서 지원됩니다"
    const val LOCKED_ARCHIVED_MESSAGE = "이전 기록에서는 휴지통 이동을 사용할 수 없습니다 · 재분석 필요"
    const val LOCKED_PARTIAL_MESSAGE = "전체 사진 접근 권한이 있어야 휴지통 이동을 사용할 수 있습니다"
    const val LOCKED_RUNNING_MESSAGE = "분석 중에는 휴지통 이동을 사용할 수 없습니다"
    const val RECOVER_HINT = "갤러리 휴지통에서 30일 내 복구할 수 있습니다"
    const val CHECK_HINT = "지울 사진을 체크하세요"

    fun supported(sdk: Int): Boolean = sdk >= MIN_SDK

    // Similar photos (C) use explicit checkboxes: no implicit candidate, even when every member is checked.
    fun isCheckboxType(type: String): Boolean = type == CHECK_ONLY_SIMILAR

    // Candidates of one group. Checkbox groups (C) only use IDs the user explicitly checked;
    // radio groups (A/B/video) use every member except the kept photo. Never includes keepId for radio groups.
    fun groupCandidates(group: ReviewGroup, keepId: String): List<String> =
        if (isCheckboxType(group.type)) group.ids.filter { it in group.trashIds }.distinct()
        else group.ids.filter { it != keepId }.distinct()

    // Candidates across one result type using the currently selected keep photo of each group.
    // For similar photos (C) keepOf is ignored: only explicitly checked IDs are returned.
    fun tabCandidates(groups: List<ReviewGroup>, type: String, keepOf: (ReviewGroup) -> String): List<String> =
        groups.filter { it.type == type }.flatMap { group -> groupCandidates(group, keepOf(group)) }.distinct()

    // Explicitly checked trash IDs in similar-photo groups (default: none).
    fun checkedCandidates(groups: List<ReviewGroup>, type: String = CHECK_ONLY_SIMILAR): List<String> =
        groups.filter { it.type == type }.flatMap { group -> group.ids.filter { it in group.trashIds } }.distinct()

    // Toggles one photo's explicit "move to trash" check in a similar-photo group.
    fun toggleTrash(group: ReviewGroup, id: String): ReviewGroup {
        if (id !in group.ids) return group
        val next = if (id in group.trashIds) group.trashIds - id else group.trashIds + id
        return group.copy(trashIds = next)
    }

    fun batch(ids: List<String>, limit: Int = MAX_PER_REQUEST): TrashBatch {
        require(limit >= 1) { "limit must be >= 1" }
        val unique = ids.distinct()
        val taken = unique.take(limit)
        return TrashBatch(taken, unique.size - taken.size, limit)
    }

    fun batchCount(total: Int, limit: Int = MAX_PER_REQUEST): Int {
        require(limit >= 1) { "limit must be >= 1" }
        return if (total <= 0) 0 else (total + limit - 1) / limit
    }

    // Starts the auto-continuation queue for every unique candidate. Returns null when there is nothing to move.
    fun startQueue(ids: List<String>, limit: Int = MAX_PER_REQUEST): TrashQueueState? {
        require(limit >= 1) { "limit must be >= 1" }
        val unique = ids.distinct()
        if (unique.isEmpty()) return null
        return TrashQueueState(
            total = unique.size,
            limit = limit,
            batchesDone = 0,
            completedIds = emptyList(),
            activeIds = unique.take(limit),
            pendingIds = unique.drop(limit)
        )
    }

    // Called when the OS dialog for the active batch returned RESULT_OK: records the completed batch and
    // prepares the next one (activeIds becomes empty after the final batch).
    fun nextBatch(queue: TrashQueueState): TrashQueueState = queue.copy(
        batchesDone = queue.batchesDone + 1,
        completedIds = queue.completedIds + queue.activeIds,
        activeIds = queue.pendingIds.take(queue.limit),
        pendingIds = queue.pendingIds.drop(queue.limit)
    )

    fun progressNotice(queue: TrashQueueState): String =
        "${queue.batchesDone}/${queue.batchesTotal} 배치 완료 · 다음 배치 진행 중 (남은 ${queue.remainingCount}장)"

    fun cancelNotice(completedCount: Int, remainingCount: Int): String =
        if (completedCount <= 0) "휴지통 이동이 취소되었습니다 · 사진은 그대로입니다"
        else "휴지통 이동이 취소되었습니다 · ${completedCount}장 완료 · ${remainingCount}장 남음"

    fun completeNotice(total: Int): String = "총 ${total}장 휴지통 이동 완료"

    fun canRequest(
        sdk: Int,
        scopeFull: Boolean,
        archived: Boolean,
        running: Boolean,
        candidateCount: Int,
    ): Boolean = supported(sdk) && scopeFull && !archived && !running && candidateCount > 0

    fun lockedReason(
        sdk: Int,
        scopeFull: Boolean,
        archived: Boolean,
        running: Boolean,
    ): String? = when {
        !supported(sdk) -> LOCKED_API_MESSAGE
        !scopeFull -> LOCKED_PARTIAL_MESSAGE
        archived -> LOCKED_ARCHIVED_MESSAGE
        running -> LOCKED_RUNNING_MESSAGE
        else -> null
    }

    fun batchNotice(total: Int, limit: Int = MAX_PER_REQUEST): String? =
        if (total > limit) "전체 ${total}장 중 한 번에 최대 ${limit}장까지 이동합니다 · 상위 ${limit}장 먼저 이동 (남은 ${total - limit}장)" else null

    // Auto-continuation subtitle: no manual re-tap needed because the queue drives every batch.
    fun queueNotice(total: Int, limit: Int = MAX_PER_REQUEST): String? =
        if (total > limit) "전체 ${total}장을 ${limit}장씩 ${batchCount(total, limit)}회 연속으로 휴지통 이동합니다 · 배치마다 OS 확인" else null

    // Groups after the approved trash request succeeded: requested IDs are removed; groups with fewer
    // than two remaining members are dropped; the kept photo and all other groups stay untouched.
    // Similar-photo checks (trashIds) are filtered to remaining members.
    fun applyTrash(groups: List<ReviewGroup>, trashedIds: Collection<String>): List<ReviewGroup> {
        val removed = trashedIds.toSet()
        return groups.mapNotNull { group ->
            val remaining = group.ids.filter { it !in removed }
            if (remaining.size < 2) return@mapNotNull null
            val keep = if (group.recommended in remaining) group.recommended else remaining.first()
            ReviewGroup(
                type = group.type,
                ids = remaining,
                recommended = keep,
                bytes = group.bytes.filterKeys { it in remaining },
                revisions = group.revisions.filterKeys { it in remaining },
                trashIds = group.trashIds.filter { it in remaining }.toSet(),
            )
        }
    }
}
