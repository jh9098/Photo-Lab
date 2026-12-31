package com.photolab.personal

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SessionPolicyTest {
    @Test fun scopeChangeInvalidatesRunning() {
        assertTrue(SessionPolicy.invalidatesRunning(PhotoScope.FULL, PhotoScope.PARTIAL))
        assertTrue(SessionPolicy.invalidatesRunning(PhotoScope.PARTIAL, PhotoScope.FULL))
        assertTrue(SessionPolicy.invalidatesRunning(PhotoScope.FULL, PhotoScope.DENIED))
        assertTrue(SessionPolicy.invalidatesRunning(PhotoScope.DENIED, PhotoScope.FULL))
    }

    @Test fun partialAlwaysInvalidatesRunningOnReturn() {
        assertTrue(SessionPolicy.invalidatesRunning(PhotoScope.PARTIAL, PhotoScope.PARTIAL))
    }

    @Test fun unchangedFullScopeKeepsRunning() {
        assertFalse(SessionPolicy.invalidatesRunning(PhotoScope.FULL, PhotoScope.FULL))
        assertFalse(SessionPolicy.invalidatesRunning(PhotoScope.DENIED, PhotoScope.DENIED))
    }

    @Test fun onlyFullAccessShowsResults() {
        assertFalse(SessionPolicy.clearsVisibleResults(PhotoScope.FULL))
        assertTrue(SessionPolicy.clearsVisibleResults(PhotoScope.PARTIAL))
        assertTrue(SessionPolicy.clearsVisibleResults(PhotoScope.DENIED))
    }

    @Test fun onlyFullAccessPersistsResults() {
        assertTrue(SessionPolicy.canPersistResults(PhotoScope.FULL))
        assertFalse(SessionPolicy.canPersistResults(PhotoScope.PARTIAL))
        assertFalse(SessionPolicy.canPersistResults(PhotoScope.DENIED))
    }

    @Test fun archivedOrDeniedRecordsCannotPreview() {
        assertTrue(SessionPolicy.canPreview(PhotoScope.FULL, archived = false))
        assertTrue(SessionPolicy.canPreview(PhotoScope.PARTIAL, archived = false))
        assertFalse(SessionPolicy.canPreview(PhotoScope.FULL, archived = true))
        assertFalse(SessionPolicy.canPreview(PhotoScope.DENIED, archived = false))
    }

    @Test fun selectionPersistsOnlyForLiveFullAccess() {
        assertTrue(SessionPolicy.canPersistSelection(PhotoScope.FULL, archived = false))
        assertFalse(SessionPolicy.canPersistSelection(PhotoScope.FULL, archived = true))
        assertFalse(SessionPolicy.canPersistSelection(PhotoScope.PARTIAL, archived = false))
        assertFalse(SessionPolicy.canPersistSelection(PhotoScope.DENIED, archived = false))
    }
}
