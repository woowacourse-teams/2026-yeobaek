package com.yeobaek.feature.group.create

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.designsystem.component.YeobaekButton

@Composable
internal fun GroupCreationButton(
    state: CreateState,
    onSubmit: () -> Unit,
    onCheckResult: () -> Unit,
    onBack: () -> Unit,
    modifier: Modifier = Modifier,
    inputValid: Boolean = true,
) {
    when ((state as? CreateState.Failure)?.error?.recovery) {
        ApiRecovery.CHECK_RESULT -> YeobaekButton(text = "목록에서 확인", onClick = onCheckResult, modifier = modifier)

        ApiRecovery.GO_BACK -> YeobaekButton(text = "돌아가기", onClick = onBack, modifier = modifier)

        else -> YeobaekButton(
            text = "모임 만들기",
            onClick = onSubmit,
            enabled = inputValid && state.canSubmit,
            modifier = modifier,
        )
    }
}
