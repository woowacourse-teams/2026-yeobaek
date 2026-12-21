package com.yeobaek.feature.group.join

import com.yeobaek.core.common.ApiErrorUi

data class JoinUiState(
    val error: ApiErrorUi? = null,
    val codeValue: String = "",
    val codeState: Boolean = false,
    val successJoin: Boolean = false,
    val isJoining: Boolean = false,
)
