package com.photolab.personal

// Pure boundary rules for permission scope changes and rescan state. Kept free of Android types so JVM tests cover it.
object SessionPolicy {
    // A running analysis must stop when the scope changed, or whenever the app is in partial access (re-check on return).
    fun invalidatesRunning(previous: PhotoScope, next: PhotoScope): Boolean = previous != next || next == PhotoScope.PARTIAL

    // Results are only shown for full access; partial or denied access hides stale groups and archived records.
    fun clearsVisibleResults(next: PhotoScope): Boolean = next != PhotoScope.FULL

    // Only a full-access analysis is archived to disk. Partial-access results stay in memory only.
    fun canPersistResults(scope: PhotoScope): Boolean = scope == PhotoScope.FULL

    // Archived (load-from-disk) records never show photo previews; they may be stale relative to the gallery.
    fun canPreview(scope: PhotoScope, archived: Boolean): Boolean = !archived && scope != PhotoScope.DENIED

    // Keep-selection is persisted only for a live full-access result.
    fun canPersistSelection(scope: PhotoScope, archived: Boolean): Boolean = !archived && scope == PhotoScope.FULL
}
