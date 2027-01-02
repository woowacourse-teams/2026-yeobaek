package com.yeobaek.feature.group.detail

import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ScreenState
import com.yeobaek.feature.group.detail.model.DetailBookUiModel
import com.yeobaek.feature.group.detail.model.GroupUiModel

data class DetailUiState(
    val refreshError: ApiErrorUi? = null,
    val bookUiModel: DetailBookUiModel = DetailBookUiModel(),
    val groupUiModel: GroupUiModel = GroupUiModel(),
    val screenState: ScreenState = ScreenState.Loading(""),
    val exitState: ExitState = ExitState.Idle,
    val blockState: BlockState = BlockState.Idle,
    val unBlockState: UnBlockState = UnBlockState.Idle,
    val aiInvite: AiInviteUiState? = null,
    val aiExpulsion: AiExpulsionUiState? = null,
    val aiFeedback: String? = null,
)
