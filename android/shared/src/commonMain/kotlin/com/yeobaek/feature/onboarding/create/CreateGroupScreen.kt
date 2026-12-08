package com.yeobaek.feature.onboarding.create

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_back_arrow
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.platform.PlatformBackHandler
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.group.create.GroupCreationButton
import com.yeobaek.feature.onboarding.create.component.GroupNameTextField
import com.yeobaek.feature.onboarding.create.component.SelectBookCard
import com.yeobaek.feature.onboarding.create.model.SelectBookUiModel
import org.jetbrains.compose.resources.painterResource

@Composable
fun CreateGroupScreen(
    uiState: CreateGroupUiState,
    onClickBack: () -> Unit,
    selectOtherBook: () -> Unit,
    onValueChangeGroupName: (String) -> Unit,
    onClickCreateGroup: () -> Unit,
    onCreated: () -> Unit,
    onCheckResult: () -> Unit,
    modifier: Modifier = Modifier,
    onRetryBook: () -> Unit = {},
) {
    val snackbarHostState = remember { SnackbarHostState() }
    val isLoading = uiState.initSelectBookState == InitSelectBookState.Loading ||
        uiState.createGroupState == CreateState.Loading
    val focusManager = LocalFocusManager.current

    PlatformBackHandler(
        enabled = true,
        onBack = {
            if (!isLoading) {
                onClickBack()
            }
        },
    )

    LaunchedEffect(uiState.createGroupState) {
        when (val state = uiState.createGroupState) {
            CreateState.Success -> onCreated()
            is CreateState.Failure -> snackbarHostState.showSnackbar(state.error.message)
            CreateState.Loading, CreateState.Idle -> Unit
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize().pointerInput(Unit) {
            detectTapGestures {
                focusManager.clearFocus()
            }
        },
        topBar = {
            TopAppBar(
                title = {
                    Text("모임 만들기")
                },
                navigationIcon = {
                    IconButton(
                        onClick = onClickBack,
                        enabled = !isLoading,
                    ) {
                        Icon(
                            painter = painterResource(Res.drawable.ic_back_arrow),
                            contentDescription = "뒤로가기 버튼",
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors().copy(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        bottomBar = {
            if (uiState.initSelectBookState !is InitSelectBookState.Failure) {
                GroupCreationButton(
                    state = uiState.createGroupState,
                    onSubmit = onClickCreateGroup,
                    onCheckResult = onCheckResult,
                    onBack = onClickBack,
                    inputValid = uiState.isGroupNameValid && !isLoading,
                    modifier = Modifier.navigationBarsPadding().padding(16.dp),
                )
            }
        },
        containerColor = MaterialTheme.colorScheme.background,
    ) { innerPadding ->
        val bookError = uiState.initSelectBookState as? InitSelectBookState.Failure
        if (bookError != null) {
            Box(Modifier.padding(innerPadding).fillMaxSize(), contentAlignment = Alignment.Center) {
                ApiErrorContent(
                    ApiErrorUi(bookError.message, bookError.recovery),
                    onRetry = onRetryBook,
                    onBack = selectOtherBook,
                )
            }
        } else {
            Column(
                modifier = Modifier.padding(innerPadding).padding(16.dp).fillMaxSize(),
                verticalArrangement = Arrangement.spacedBy(32.dp),
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text("모임 이름을 정해주세요", style = MaterialTheme.typography.titleLarge)
                    Spacer(modifier = Modifier.height(12.dp))
                    Text(
                        "선택한 \"${uiState.selectBookUiModel.title}\"(으)로 함께 읽을 모임을 만들어요.",
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
                SelectBookCard(
                    title = uiState.selectBookUiModel.title,
                    authors = uiState.selectBookUiModel.authors,
                    coverUrl = uiState.selectBookUiModel.coverUrl,
                    selectOtherBook = selectOtherBook,
                    enabled = !isLoading,
                )
                GroupNameTextField(
                    value = uiState.groupName,
                    onValueChange = onValueChangeGroupName,
                    isError = !uiState.isGroupNameValid,
                    enabled = !isLoading,
                )
            }
        }
    }
    if (isLoading) {
        LoadingIndicator()
    }
}

@Composable
private fun LoadingIndicator() {
    Box(
        modifier = Modifier.fillMaxSize().background(color = Color.Black.copy(alpha = 0.5f)),
        contentAlignment = Alignment.Center,
    ) {
        CircularProgressIndicator()
    }
}

@Preview(showBackground = true, name = "온보딩 모임 생성 화면")
@Composable
private fun CreateGroupScreenPreview() {
    YeobaekTheme {
        CreateGroupScreen(
            uiState = CreateGroupUiState(
                selectBookUiModel = SelectBookUiModel(
                    id = 0L,
                    title = "The Great Gatsby",
                    authors = "F. Scott Fitzgerald",
                ),
            ),
            onClickBack = {},
            selectOtherBook = {},
            onValueChangeGroupName = {},
            onClickCreateGroup = {},
            onCreated = {},
            onCheckResult = {},
        )
    }
}
