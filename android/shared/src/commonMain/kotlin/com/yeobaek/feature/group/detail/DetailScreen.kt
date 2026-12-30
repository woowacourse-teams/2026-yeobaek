package com.yeobaek.feature.group.detail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboard
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.isLandscape
import com.yeobaek.core.common.shouldCopySnackbar
import com.yeobaek.core.common.toClipEntry
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.component.YeobaekButton
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.invitation.InviteLink
import com.yeobaek.core.invitation.rememberInviteShareSheet
import com.yeobaek.feature.group.detail.component.AiExpulsionDialog
import com.yeobaek.feature.group.detail.component.AiInviteEntryCard
import com.yeobaek.feature.group.detail.component.AiInviteSheet
import com.yeobaek.feature.group.detail.component.BlockDialog
import com.yeobaek.feature.group.detail.component.DeleteGroupDialog
import com.yeobaek.feature.group.detail.component.DetailTopAppBar
import com.yeobaek.feature.group.detail.component.GroupBookCard
import com.yeobaek.feature.group.detail.component.GroupBookInfoCard
import com.yeobaek.feature.group.detail.component.GroupUserCard
import com.yeobaek.feature.group.detail.component.InviteCodeCard
import com.yeobaek.feature.group.detail.model.UserUiModel
import kotlin.uuid.Uuid
import kotlinx.coroutines.launch

@Composable
fun DetailScreen(
    uiState: DetailUiState,
    onInviteCodeCopy: () -> Unit,
    onExitRequest: () -> Unit,
    onBackClick: () -> Unit,
    onReadClick: () -> Unit,
    onExitClick: () -> Unit,
    onBlockUser: (otherUserId: Int) -> Unit,
    onUnBlockUser: (otherUserId: Int) -> Unit,
    navigateToHome: () -> Unit,
    modifier: Modifier = Modifier,
    onInviteShareSubmitted: (EventResult, String?) -> Unit = { _, _ -> },
    notificationState: GroupNotificationUiState? = null,
    onNotificationClick: () -> Unit = {},
    onNotificationErrorShown: () -> Unit = {},
    onRetry: () -> Unit = {},
    onRefreshErrorShown: () -> Unit = {},
    onAiAction: (GroupAiAction) -> Unit = {},
) {
    val shareSheet = rememberInviteShareSheet()
    val clipboard = LocalClipboard.current
    val coroutineScope = rememberCoroutineScope()
    val snackbarHostState = remember { SnackbarHostState() }
    var showDeleteDialog by remember { mutableStateOf(false) }
    var showBlockDialog by remember { mutableStateOf(false) }
    var chooseOtherInfo by remember { mutableStateOf(UserUiModel()) }

    LaunchedEffect(uiState.refreshError) {
        uiState.refreshError?.let { error ->
            coroutineScope.launch {
                val result = snackbarHostState.showSnackbar(error.message, actionLabel = "다시 시도")
                if (result == androidx.compose.material3.SnackbarResult.ActionPerformed) onRetry()
            }
            onRefreshErrorShown()
        }
    }

    val notificationError = notificationState?.error.takeIf { uiState.screenState == ScreenState.Success }
    LaunchedEffect(notificationError) {
        notificationError?.let {
            snackbarHostState.showSnackbar(it)
            onNotificationErrorShown()
        }
    }

    LaunchedEffect(uiState.aiFeedback) {
        val message = uiState.aiFeedback ?: return@LaunchedEffect
        onAiAction(GroupAiAction.ConsumeFeedback)
        coroutineScope.launch {
            snackbarHostState.currentSnackbarData?.dismiss()
            snackbarHostState.showSnackbar(message, duration = SnackbarDuration.Short)
        }
    }

    LaunchedEffect(uiState.exitState) {
        when (uiState.exitState) {
            is ExitState.Success -> {
                navigateToHome()
            }

            is ExitState.Failure -> {
                snackbarHostState.showSnackbar(
                    message = uiState.exitState.message,
                    duration = SnackbarDuration.Short,
                )
            }

            is ExitState.Idle, ExitState.Loading -> return@LaunchedEffect
        }
    }

    LaunchedEffect(uiState.blockState) {
        when (uiState.blockState) {
            is BlockState.Success -> {
                snackbarHostState.showSnackbar(
                    message = "사용자를 차단했습니다.",
                    duration = SnackbarDuration.Short,
                )
            }

            is BlockState.Failure -> {
                snackbarHostState.showSnackbar(
                    message = uiState.blockState.message,
                    duration = SnackbarDuration.Short,
                )
            }

            is BlockState.Idle, BlockState.Loading -> return@LaunchedEffect
        }
    }

    LaunchedEffect(uiState.unBlockState) {
        when (uiState.unBlockState) {
            is UnBlockState.Success -> {
                snackbarHostState.showSnackbar(
                    message = "차단을 해제했습니다.",
                    duration = SnackbarDuration.Short,
                )
            }

            is UnBlockState.Failure -> {
                snackbarHostState.showSnackbar(
                    message = uiState.unBlockState.message,
                    duration = SnackbarDuration.Short,
                )
            }

            is UnBlockState.Idle, UnBlockState.Loading -> return@LaunchedEffect
        }
    }

    Scaffold(
        modifier = modifier
            .fillMaxSize(),
        topBar = {
            val showGroupActions = uiState.screenState == ScreenState.Success
            val requestExit = {
                onExitRequest()
                showDeleteDialog = true
            }
            DetailTopAppBar(
                title = uiState.groupUiModel.name.ifBlank { "모임 상세" },
                onBackClick = onBackClick,
                notificationState = notificationState.takeIf { showGroupActions },
                onNotificationClick = onNotificationClick,
                onExitClick = requestExit.takeIf { showGroupActions },
            )
        },
        bottomBar = {
            if (uiState.screenState == ScreenState.Success) {
                NavigationBar(
                    containerColor = MaterialTheme.colorScheme.background,
                ) {
                    YeobaekButton(
                        text = if (uiState.bookUiModel.currentProgress == 0) "읽기 시작" else "이어 읽기",
                        onClick = onReadClick,
                        modifier = Modifier.navigationBarsPadding().padding(horizontal = 16.dp),
                    )
                }
            }
        },
        snackbarHost = {
            SnackbarHost(
                hostState = snackbarHostState,
            )
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        if (uiState.screenState != ScreenState.Success) {
            Box(
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                when (uiState.screenState) {
                    is ScreenState.Loading -> CircularProgressIndicator()

                    is ScreenState.Error -> ApiErrorContent(
                        uiState.screenState.error,
                        onRetry = onRetry,
                        onBack = navigateToHome,
                    )

                    ScreenState.Success -> Unit
                }
            }
            return@Scaffold
        }
        val landscape = isLandscape()
        val scrollState = rememberScrollState()
        BoxWithConstraints(modifier = Modifier.padding(innerPadding).fillMaxSize()) {
            val viewportHeight = maxHeight
            // Short viewports may have no room for participant rows below the fixed cards.
            val scrollContent = landscape || viewportHeight < 600.dp
            val contentModifier = if (scrollContent) {
                Modifier.fillMaxSize().verticalScroll(scrollState).padding(bottom = 16.dp)
            } else {
                Modifier.fillMaxSize()
            }
            Column(modifier = contentModifier) {
                // 책 정보
                GroupBookCard(
                    uri = uiState.bookUiModel.uri,
                    modifier = Modifier.padding(horizontal = 16.dp),
                ) {
                    GroupBookInfoCard(
                        title = uiState.bookUiModel.title,
                        authors = uiState.bookUiModel.author,
                        currentProgress = uiState.bookUiModel.currentProgress,
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
                AiInviteEntryCard(
                    onInviteClick = { onAiAction(GroupAiAction.OpenInvite) },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                // 초대 코드 컴포넌트
                InviteCodeCard(
                    groupCode = uiState.groupUiModel.groupCode,
                    onClick = {
                        onInviteCodeCopy()
                        coroutineScope.launch {
                            clipboard.setClipEntry(uiState.groupUiModel.groupCode.toClipEntry())
                            snackbarHostState.currentSnackbarData?.dismiss()

                            if (shouldCopySnackbar()) {
                                snackbarHostState.showSnackbar(
                                    message = "초대 코드를 복사했습니다.",
                                    duration = SnackbarDuration.Short,
                                )
                            }
                        }
                    },
                    onShareClick = {
                        val code = uiState.groupUiModel.groupCode
                        val name = uiState.groupUiModel.name.ifBlank { uiState.bookUiModel.title }
                        val shareId = if (InviteLink.isValidCode(code)) Uuid.random().toString() else null
                        val result = when {
                            shareId == null -> EventResult.INVALID
                            shareSheet.share(InviteLink.shareText(name, code, shareId)) -> EventResult.SUCCESS
                            else -> EventResult.FAILURE
                        }
                        onInviteShareSubmitted(result, shareId)
                        if (result != EventResult.SUCCESS) {
                            coroutineScope.launch {
                                snackbarHostState.showSnackbar(
                                    "공유창을 열 수 없어요. 초대코드를 복사해 전달해주세요.",
                                )
                            }
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(24.dp))
                val participantsModifier = if (scrollContent) {
                    Modifier.heightIn(max = viewportHeight)
                } else {
                    Modifier.weight(1f)
                }
                // 모임에 참여한 사람들
                GroupUserCard(
                    users = uiState.groupUiModel.users,
                    onClick = {
                        chooseOtherInfo = it
                        if (!chooseOtherInfo.blocked) {
                            showBlockDialog = true
                        } else {
                            onUnBlockUser(chooseOtherInfo.id)
                        }
                    },
                    modifier = participantsModifier.padding(horizontal = 16.dp),
                    aiParticipants = uiState.groupUiModel.aiParticipants,
                    onExpelAi = { onAiAction(GroupAiAction.OpenExpulsion(it)) },
                )
            }
        }
        uiState.aiInvite?.let { AiInviteSheet(it, onAiAction) }
        uiState.aiExpulsion?.let { AiExpulsionDialog(it, onAiAction) }
        if (showDeleteDialog) {
            DeleteGroupDialog(
                onDismissRequest = { showDeleteDialog = false },
                onConfirm = {
                    showDeleteDialog = false
                    onExitClick()
                },
            )
        }

        if (showBlockDialog) {
            BlockDialog(
                onDismissRequest = { showBlockDialog = false },
                onConfirm = {
                    showBlockDialog = false
                    onBlockUser(chooseOtherInfo.id)
                },
            )
        }
    }
}

@Preview(showBackground = true, name = "모임 상세 화면")
@Composable
private fun DetailScreenPreview() {
    YeobaekTheme {
        DetailScreen(
            uiState = DetailUiState(),
            onBackClick = {},
            onInviteCodeCopy = {},
            onExitRequest = {},
            onReadClick = {},
            onExitClick = {},
            onBlockUser = {},
            onUnBlockUser = {},
            navigateToHome = {},
        )
    }
}
