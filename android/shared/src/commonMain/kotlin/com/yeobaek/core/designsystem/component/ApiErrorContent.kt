package com.yeobaek.core.designsystem.component

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery

@Composable
fun ApiErrorContent(
    error: ApiErrorUi,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null,
    onBack: (() -> Unit)? = null,
    onCheckResult: (() -> Unit)? = null,
) {
    val action = when (error.recovery) {
        ApiRecovery.RETRY -> onRetry
        ApiRecovery.GO_BACK -> onBack
        ApiRecovery.CHECK_RESULT -> onCheckResult
        ApiRecovery.EDIT_INPUT -> null
    }
    val label = when (error.recovery) {
        ApiRecovery.CHECK_RESULT -> "목록에서 확인"
        ApiRecovery.GO_BACK -> "돌아가기"
        else -> "다시 시도"
    }
    Column(
        modifier.fillMaxWidth().padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(error.message, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        if (action != null) YeobaekButton(text = label, onClick = action)
    }
}
