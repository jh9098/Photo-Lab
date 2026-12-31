package com.photolab.personal

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FailureMessageTest {
    @Test fun includesExceptionMessage() {
        assertEquals("분석 실패: 사진 저장 볼륨이 변경됨: 다시 분석하세요", FailureMessage.describe(IllegalStateException("사진 저장 볼륨이 변경됨: 다시 분석하세요")))
    }

    @Test fun fallsBackToClassNameWhenMessageMissing() {
        assertEquals("분석 실패: IllegalStateException", FailureMessage.describe(IllegalStateException()))
        assertEquals("분석 실패: IllegalArgumentException", FailureMessage.describe(IllegalArgumentException("   ")))
    }

    @Test fun newlinesAreFlattened() {
        assertEquals("분석 실패: 첫 줄 둘째 줄", FailureMessage.describe(RuntimeException("첫 줄\n둘째 줄")))
    }

    @Test fun longMessageIsTruncated() {
        val long = "가".repeat(FailureMessage.MAX_LENGTH + 50)
        val described = FailureMessage.describe(RuntimeException(long))
        assertEquals("분석 실패: " + "가".repeat(FailureMessage.MAX_LENGTH) + "…", described)
        assertTrue(described.length < "분석 실패: ".length + long.length + 1)
    }
}
