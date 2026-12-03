package com.yeobaek

import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.apiError
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ApiErrorUiTest {
    @Test
    fun businessErrorsOfferInputCorrectionOrNavigationInsteadOfRetry() {
        for ((code, recovery) in listOf(
            "DUPLICATE_NICKNAME" to ApiRecovery.EDIT_INPUT,
            "JOIN_CODE_NOT_FOUND" to ApiRecovery.EDIT_INPUT,
            "NOT_CLUB_MEMBER" to ApiRecovery.GO_BACK,
            "PASSAGE_NOT_FOUND" to ApiRecovery.GO_BACK,
        )) {
            val error = ApiException(ApiFailureKind.REJECTED, 400, code).apiError()
            assertEquals(recovery, error.recovery)
            assertFalse(error.canRetry)
        }
    }

    @Test
    fun transportFailuresAllowReadRetryButUncertainCreationRequiresResultCheck() {
        for (kind in listOf(ApiFailureKind.CONNECTION, ApiFailureKind.TIMEOUT, ApiFailureKind.SERVER)) {
            val failure = ApiException(kind)
            assertTrue(failure.apiError().canRetry)
            assertEquals(ApiRecovery.CHECK_RESULT, failure.apiError(checkCreationResult = true).recovery)
        }
    }

    @Test
    fun unknownExceptionsNeverExposeInternalMessages() {
        val error = IllegalStateException("private server detail").apiError("목록을 불러오지 못했어요.")
        assertEquals("목록을 불러오지 못했어요.", error.message)
        assertFalse(error.message.contains("private"))
    }

    @Test
    fun invalidRequestRequiresEditingOnlyWhenTheRequestHasEditableInput() {
        val failure = ApiException(ApiFailureKind.REJECTED, 400, "INVALID_REQUEST")
        assertEquals(ApiRecovery.EDIT_INPUT, failure.apiError(inputRequest = true).recovery)
        assertEquals(ApiRecovery.GO_BACK, failure.apiError().recovery)
    }
}
