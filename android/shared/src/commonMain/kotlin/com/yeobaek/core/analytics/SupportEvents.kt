package com.yeobaek.core.analytics

data class SupportInquiryClicked(val attemptId: String) : AnalyticsEvent {
    override val name = "support_inquiry_clicked"
    override val properties = mapOf(
        "attempt_id" to attemptId,
        "entry_point" to ENTRY_POINT,
    )
}

data class SupportLinkOpenResult(
    val attemptId: String,
    val result: EventResult,
    val reason: SupportLinkFailureReason? = null,
) : AnalyticsEvent {
    override val name = "support_link_open_result"
    override val properties = buildMap {
        put("attempt_id", attemptId)
        put("entry_point", ENTRY_POINT)
        put("result", result.value)
        reason?.let { put("reason", it.value) }
    }
}

enum class SupportLinkFailureReason(val value: String) {
    NOT_OPENED("not_opened"),
    UNEXPECTED_EXCEPTION("unexpected_exception"),
}

private const val ENTRY_POINT = "my_page"
