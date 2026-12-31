package com.photolab.personal

// Pure formatting for the user-visible analysis failure message. Kept free of Android types so JVM tests cover it.
// Previously only the exception class name was shown (e.g. "분석 실패: IllegalStateException"), hiding the actual reason.
object FailureMessage {
    const val MAX_LENGTH = 160

    fun describe(e: Throwable): String {
        val detail = e.message?.trim()?.takeIf { it.isNotEmpty() } ?: e.javaClass.simpleName
        val single = detail.replace('\n', ' ').replace('\r', ' ')
        val shown = if (single.length > MAX_LENGTH) single.take(MAX_LENGTH) + "…" else single
        return "분석 실패: $shown"
    }
}
