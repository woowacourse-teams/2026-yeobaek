package com.yeobaek.feature.onboarding.selectbook

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.yeobaek.core.analytics.BookListVisitTracker
import com.yeobaek.core.analytics.BookMetadataSection
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.TrackBookList
import com.yeobaek.core.common.getGridCount
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.platform.PlatformBackHandler
import com.yeobaek.feature.book.detail.BookDetailContent
import com.yeobaek.feature.book.detail.BookDetailState
import com.yeobaek.feature.onboarding.selectbook.component.OnboardingBookCard
import com.yeobaek.feature.onboarding.selectbook.component.OnboardingBottomSheetContent
import com.yeobaek.feature.onboarding.selectbook.component.OnboardingJoinCard
import com.yeobaek.feature.onboarding.selectbook.component.OnboardingSearchTextField
import com.yeobaek.feature.onboarding.selectbook.model.OnboardingBookUiModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OnboardingScreen(
    uiState: OnboardingUiState,
    title: String,
    navigateToHome: () -> Unit,
    onClickSkip: () -> Unit,
    navigateToJoin: () -> Unit,
    onSelectBook: (Long) -> Unit,
    onReadBook: () -> Unit,
    onBackBookDetail: () -> Unit,
    onRetryBookDetail: () -> Unit,
    onDismissBottomSheet: () -> Unit,
    onClickPublicRoom: (Long) -> Unit,
    onClickCreateRoom: (Long) -> Unit,
    closeBottomSheet: () -> Unit,
    updateSearchTextValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    bookListTracker: BookListVisitTracker? = null,
    onMetadataViewed: (BookMetadataSection) -> Unit = {},
    onRetryBooks: () -> Unit = {},
) {
    var isLoading by remember { mutableStateOf(false) }
    val snackbarHostState = remember { SnackbarHostState() }
    val sheetState = rememberModalBottomSheetState()
    val bookGridState = rememberLazyGridState()

    PlatformBackHandler(
        enabled = uiState.bookDetailState !is BookDetailState.Idle && !uiState.selectedBookUiState.isSelected,
        onBack = onBackBookDetail,
    )

    LaunchedEffect(uiState.searchTextValue) {
        bookGridState.scrollToItem(0)
    }

    LaunchedEffect(uiState.initBookState) {
        when (uiState.initBookState) {
            is InitBookState.Loading -> {
                isLoading = true
            }

            is InitBookState.Success -> {
                isLoading = false
            }

            is InitBookState.Failure -> {
                isLoading = false
                snackbarHostState.showSnackbar(
                    message = (uiState.initBookState).message,
                )
            }

            is InitBookState.Idle -> return@LaunchedEffect
        }
    }

    LaunchedEffect(uiState.publicRoomState) {
        when (uiState.publicRoomState) {
            is PublicRoomState.Loading -> {
                isLoading = true
            }

            is PublicRoomState.Success -> {
                isLoading = false
                closeBottomSheet()
                navigateToHome()
            }

            is PublicRoomState.Failure -> {
                isLoading = false
                snackbarHostState.showSnackbar(
                    message = (uiState.publicRoomState).message,
                )
            }

            is PublicRoomState.Idle -> return@LaunchedEffect
        }
    }

    Scaffold(
        topBar = {
            if (uiState.bookDetailState is BookDetailState.Idle) {
                TopAppBar(
                    title = {},
                    actions = {
                        TextButton(
                            onClick = {
                                onClickSkip()
                                navigateToHome()
                            },
                        ) {
                            Text("건너뛰기")
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors().copy(
                        containerColor = MaterialTheme.colorScheme.background,
                    ),
                )
            }
        },
        snackbarHost = {
            SnackbarHost(hostState = snackbarHostState)
        },
        containerColor = MaterialTheme.colorScheme.background,
        modifier = modifier.fillMaxSize(),
    ) { innerPadding ->
        if (uiState.bookDetailState !is BookDetailState.Idle) {
            BookDetailContent(
                state = uiState.bookDetailState,
                onBackClick = onBackBookDetail,
                onReadClick = onReadBook,
                onRetry = onRetryBookDetail,
                onMetadataViewed = onMetadataViewed,
            )
        } else {
            if (bookListTracker != null) {
                val displayedBooks = uiState.bookUiModelList.takeIf {
                    uiState.initBookState is InitBookState.Success &&
                        uiState.searchState !is SearchState.Loading &&
                        uiState.searchState !is SearchState.Failure
                }
                TrackBookList(bookListTracker, bookGridState, displayedBooks?.map { it.id })
            }
            Column(
                modifier = modifier.padding(innerPadding).padding(horizontal = 20.dp).fillMaxSize(),
                horizontalAlignment = Alignment.Start,
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                Text(title, style = MaterialTheme.typography.headlineLarge)
                Text("책을 고르면 함께 읽는 방식을 선택할 수 있어요.", style = MaterialTheme.typography.bodyMedium)
                OnboardingJoinCard(
                    navigateToJoin = navigateToJoin,
                )
                OnboardingSearchTextField(
                    searchTextValue = uiState.searchTextValue,
                    updateSearchTextValue = updateSearchTextValue,
                    enabled = uiState.initBookState is InitBookState.Success,
                )
                Text("책 목록", style = MaterialTheme.typography.headlineMedium)
                val initialFailure = uiState.initBookState as? InitBookState.Failure
                val searchFailure = uiState.searchState as? SearchState.Failure
                when {
                    initialFailure != null -> ApiErrorContent(
                        ApiErrorUi(initialFailure.message, initialFailure.recovery),
                        onRetry = onRetryBooks,
                        onBack = {
                            onClickSkip()
                            navigateToHome()
                        },
                    )

                    uiState.initBookState !is InitBookState.Success -> BookListStatus(
                        message = "책 로딩중...",
                        modifier = Modifier.weight(1f),
                    )

                    searchFailure != null -> ApiErrorContent(
                        ApiErrorUi(searchFailure.message, searchFailure.recovery),
                        onRetry = onRetryBooks,
                        onBack = {
                            onClickSkip()
                            navigateToHome()
                        },
                    )

                    uiState.searchState is SearchState.Loading -> BookListStatus(
                        message = "책 검색중...",
                        modifier = Modifier.weight(1f),
                    )

                    uiState.bookUiModelList.isEmpty() -> BookListStatus(
                        message = if (uiState.searchTextValue.isBlank()) "선택할 수 있는 책이 없어요." else "검색 결과가 없어요.",
                        modifier = Modifier.weight(1f),
                    )

                    else -> LazyVerticalGrid(
                        columns = GridCells.Fixed(getGridCount()),
                        state = bookGridState,
                        modifier = Modifier.weight(1f),
                        horizontalArrangement = Arrangement.spacedBy(20.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                        items(uiState.bookUiModelList, key = { it.id }) { bookUiModel ->
                            OnboardingBookCard(
                                title = bookUiModel.title,
                                authors = bookUiModel.authors,
                                coverUrl = bookUiModel.coverUrl,
                                genres = bookUiModel.genres,
                                hashtags = bookUiModel.hashtags,
                                onClick = { onSelectBook(bookUiModel.id) },
                            )
                        }
                    }
                }
            }
        }

        if (uiState.selectedBookUiState.isSelected) {
            ModalBottomSheet(
                onDismissRequest = onDismissBottomSheet,
                sheetState = sheetState,
                containerColor = MaterialTheme.colorScheme.surface,
            ) {
                OnboardingBottomSheetContent(
                    title = uiState.selectedBookUiState.selectedBook?.title ?: "제목없음",
                    onClickPublicRoom = {
                        onClickPublicRoom(uiState.selectedBookUiState.selectedBook?.id ?: 0L)
                    },
                    onClickCreateRoom = {
                        onClickCreateRoom(uiState.selectedBookUiState.selectedBook?.id ?: 0L)
                    },
                )
            }
        }
    }
    if (isLoading) {
        LoadingIndicator()
    }
}

@Composable
private fun BookListStatus(
    message: String,
    modifier: Modifier = Modifier,
    isError: Boolean = false,
) {
    Box(
        modifier = modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = message,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            style = MaterialTheme.typography.bodyMedium,
        )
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

@Preview(showBackground = true, name = "온보딩 화면")
@Composable
private fun OnboardingScreenPreview() {
    YeobaekTheme {
        OnboardingScreen(
            title = "어떤 책을 읽어볼까요?",
            uiState = OnboardingUiState(
                bookUiModelList = listOf(
                    OnboardingBookUiModel(
                        id = 0L,
                        title = "The Great Gatsby",
                        authors = "F. Scott Fitzgerald",
                        coverUrl = "https://template.canva.com/EAF8mKE9JzY/1/0/1003w-F9EPCH-Tgf0.jpg",
                    ),
                    OnboardingBookUiModel(
                        id = 1L,
                        title = "To Kill a Mockingbird",
                        authors = "Harper Lee",
                    ),
                    OnboardingBookUiModel(
                        id = 2L,
                        title = "1984",
                        authors = "George Orwell",
                    ),
                    OnboardingBookUiModel(
                        id = 3L,
                        title = "Pride and Prejudice",
                        authors = "Jane Austen",
                    ),
                    OnboardingBookUiModel(
                        id = 4L,
                        title = "The Catcher in the Rye",
                        authors = "J.D. Salinger",
                    ),
                ),
            ),
            updateSearchTextValue = {},
            navigateToHome = {},
            onClickSkip = {},
            navigateToJoin = {},
            onSelectBook = {},
            onReadBook = {},
            onBackBookDetail = {},
            onRetryBookDetail = {},
            onDismissBottomSheet = {},
            onClickPublicRoom = {},
            onClickCreateRoom = {},
            closeBottomSheet = {},
        )
    }
}
