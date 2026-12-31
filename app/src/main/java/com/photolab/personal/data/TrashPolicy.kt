package com.photolab.personal.data

data class TrashBatch(val ids: List<String>, val remaining: Int, val limit: Int)

// Pure rules for the safe, user-approved trash flow (MediaStore.createTrashRequest).
// The app never permanently deletes: the OS shows its own confirmation dialog and moves the files to the
// system trash, where they can be restored for 30 days. Kept free of Android types so JVM tests cover it.
object TrashPolicy {
    const val MAX_PER_REQUEST = 100
    const val MIN_SDK = 30
    const val LOCKED_API_MESSAGE = "휴지통 이동은 Android 11 이상에서 지원됩니다"
    const val LOCKED_ARCHIVED_MESSAGE = "이전 기록에서는 휴지통 이동을 사용할 수 없습니다 · 재분석 필요"
    const val LOCKED_PARTIAL_MESSAGE = "전체 사진 접근 권한이 있어야 휴지통 이동을 사용할 수 있습니다"
    const val LOCKED_RUNNING_MESSAGE = "분석 중에는 휴지통 이동을 사용할 수 없습니다"
    const val RECOVER_HINT = "갤러리 휴지통에서 30일 내 복구할 수 있습니다"

    fun supported(sdk: Int): Boolean = sdk >= MIN_SDK

    // Every member except the kept photo. Never includes keepId.
    fun groupCandidates(group: ReviewGroup, keepId: String): List<String> =
        group.ids.filter { it != keepId }.distinct()

    // Candidates across one result type using the currently selected keep photo of each group.
    fun tabCandidates(groups: List<ReviewGroup>, type: String, keepOf: (ReviewGroup) -> String): List<String> =
        groups.filter { it.type == type }.flatMap { group ->
            group.ids.filter { it != keepOf(group) }
        }.distinct()

    fun batch(ids: List<String>, limit: Int = MAX_PER_REQUEST): TrashBatch {
        require(limit >= 1) { "limit must be >= 1" }
        val unique = ids.distinct()
        val taken = unique.take(limit)
        return TrashBatch(taken, unique.size - taken.size, limit)
    }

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

    // Groups after the approved trash request succeeded: requested IDs are removed; groups with fewer
    // than two remaining members are dropped; the kept photo and all other groups stay untouched.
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
            )
        }
    }
}
