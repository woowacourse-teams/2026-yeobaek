package com.yeobaek.feature.group.create

import com.yeobaek.core.common.ApiErrorUi

sealed interface CreateState {
    val canSubmit: Boolean
        get() = when (this) {
            Idle -> true
            is Failure -> error.canRetry
            Loading, Success -> false
        }

    data object Idle : CreateState
    data object Loading : CreateState
    data object Success : CreateState
    data class Failure(val error: ApiErrorUi) : CreateState
}
