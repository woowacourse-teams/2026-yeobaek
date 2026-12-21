package com.yeobaek.feature.mypage

import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.analytics.SupportInquiryClicked
import com.yeobaek.core.analytics.SupportLinkFailureReason
import com.yeobaek.core.analytics.SupportLinkOpenResult
import com.yeobaek.core.common.ExternalLinkOpener
import com.yeobaek.core.config.SupportConfig
import kotlin.uuid.Uuid
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal suspend fun openSupportInquiry(
    linkOpener: ExternalLinkOpener,
    trackEvent: (AnalyticsEvent) -> Unit,
): Boolean {
    val attemptId = Uuid.random().toString()
    trackSupportEvent { trackEvent(SupportInquiryClicked(attemptId)) }

    val reason = try {
        if (linkOpener.open(SupportConfig.CHAT_URL)) null else SupportLinkFailureReason.NOT_OPENED
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        SupportLinkFailureReason.UNEXPECTED_EXCEPTION
    }
    currentCoroutineContext().ensureActive()

    val opened = reason == null
    val result = if (opened) EventResult.SUCCESS else EventResult.FAILURE
    trackSupportEvent { trackEvent(SupportLinkOpenResult(attemptId, result, reason)) }
    return opened
}

private inline fun trackSupportEvent(track: () -> Unit) {
    try {
        track()
    } catch (exception: CancellationException) {
        throw exception
    } catch (_: Exception) {
        // Analytics availability must not affect the user's inquiry.
    }
}
