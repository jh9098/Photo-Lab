package com.photolab.personal.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class RevisionPolicyTest {
    @Test fun fingerprintIsStable() {
        assertEquals(
            RevisionPolicy.fingerprint("v1", 1, 2, null),
            RevisionPolicy.fingerprint("v1", 1, 2, null)
        )
    }

    @Test fun versionChangeIsDetected() {
        assertNotEquals(
            RevisionPolicy.fingerprint("v1", 1, 2, null),
            RevisionPolicy.fingerprint("v2", 1, 2, null)
        )
    }

    @Test fun generationChangeIsDetected() {
        assertNotEquals(
            RevisionPolicy.fingerprint("v1", 1, 2, null),
            RevisionPolicy.fingerprint("v1", 1, 3, null)
        )
    }

    @Test fun fieldBoundariesDoNotCollide() {
        assertNotEquals(RevisionPolicy.fingerprint("ab", "c"), RevisionPolicy.fingerprint("a", "bc"))
    }

    @Test fun nullDiffersFromEmptyString() {
        assertNotEquals(RevisionPolicy.fingerprint(null), RevisionPolicy.fingerprint(""))
    }

    @Test fun reusableOnlyWhenFingerprintMatchesAndNoIssue() {
        val a = RevisionPolicy.fingerprint("v1", 1, 2, null)
        assertTrue(RevisionPolicy.reusable(a, a, null))
        assertFalse(RevisionPolicy.reusable(a, a, "READ_FAILED"))
        assertFalse(RevisionPolicy.reusable(null, a, null))
    }
}
