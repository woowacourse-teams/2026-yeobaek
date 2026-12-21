package com.yeobaek.feature.onboarding.selectbook.navigation

import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import com.yeobaek.core.analytics.BookDetailEntryPoint
import com.yeobaek.core.analytics.BookSearchEnd
import com.yeobaek.core.analytics.ReadingOnboardingSkipped
import com.yeobaek.core.analytics.bookDetailScreenProperties
import com.yeobaek.core.app.AppContainer
import com.yeobaek.core.common.TrackBookSearch
import com.yeobaek.core.common.TrackScreen
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.feature.book.detail.BookDetailState
import com.yeobaek.feature.onboarding.selectbook.OnboardingScreen
import com.yeobaek.feature.onboarding.selectbook.OnboardingViewModel
import com.yeobaek.feature.onboarding.selectbook.SearchState
import kotlinx.serialization.Serializable

@Serializable
data object Onboarding

fun NavController.navigateToOnboarding(
    navOptions: NavOptions? = null,
) {
    navigate(
        route = Onboarding,
        navOptions = navOptions,
    )
}

fun NavGraphBuilder.onboardingNavGraph(
    appContainer: AppContainer,
    navigateToHome: () -> Unit,
    navigateToJoin: (Boolean) -> Unit,
    navigateToOnboardingCreate: (Long, String) -> Unit,
) {
    composable<Onboarding> {
        val onBoardingViewModel: OnboardingViewModel = viewModel(
            factory = OnboardingViewModel.onboardingViewModelFactory(
                bookRepository = appContainer.bookRepository,
                publicRoomRepository = appContainer.publicRoomRepository,
                crashReporter = appContainer.crashReporter,
                analyticsTracker = appContainer.analyticsTracker,
            ),
        )

        val appConfig by appContainer.appConfigRepository.state.collectAsStateWithLifecycle()
        val uiState = onBoardingViewModel.uiState
        val detailBookId = uiState.selectedBookUiState.selectedBook?.id
        val isBookDetailVisible = uiState.bookDetailState !is BookDetailState.Idle && detailBookId != null
        TrackScreen(
            crashReporter = appContainer.crashReporter,
            analyticsTracker = appContainer.analyticsTracker,
            screen = if (isBookDetailVisible) TrackedScreen.BOOK_DETAIL else TrackedScreen.ONBOARDING,
            properties = if (isBookDetailVisible) {
                bookDetailScreenProperties(
                    bookId = requireNotNull(detailBookId),
                    entryPoint = BookDetailEntryPoint.ONBOARDING.value,
                    onboardingAttemptId = onBoardingViewModel.currentAttemptId,
                    detailVisitId = onBoardingViewModel.detailVisit.id,
                )
            } else {
                emptyMap()
            },
        )
        TrackBookSearch(
            tracker = onBoardingViewModel.bookSearchTracker,
            isVisible = uiState.bookDetailState is BookDetailState.Idle,
            resultVersion = uiState.searchResultVersion,
            resultCount = uiState.bookUiModelList.size.takeIf { uiState.searchState is SearchState.Success },
        )

        OnboardingScreen(
            uiState = onBoardingViewModel.uiState,
            title = appConfig.sessionMessages.onboardingTitle,
            updateSearchTextValue = onBoardingViewModel::updateSearchTextValue,
            navigateToHome = {
                onBoardingViewModel.bookSearchTracker.close(BookSearchEnd.NAVIGATION)
                navigateToHome()
                appContainer.guideOnboardingPreferences.saveOnboardingState(true)
            },
            onClickSkip = {
                appContainer.analyticsTracker.track(ReadingOnboardingSkipped)
            },
            navigateToJoin = {
                onBoardingViewModel.bookSearchTracker.close(BookSearchEnd.NAVIGATION)
                navigateToJoin(true)
            },
            onSelectBook = onBoardingViewModel::onSelectBook,
            onReadBook = onBoardingViewModel::showReadingOptions,
            bookListTracker = onBoardingViewModel.bookListTracker,
            onMetadataViewed = onBoardingViewModel::onMetadataViewed,
            onBackBookDetail = onBoardingViewModel::closeBookDetail,
            onRetryBookDetail = onBoardingViewModel::retryBookDetail,
            onRetryBooks = onBoardingViewModel::retryBooks,
            onDismissBottomSheet = onBoardingViewModel::dismissDialog,
            onClickPublicRoom = { bookId ->
                onBoardingViewModel.onClickJoinPublicRoom(bookId = bookId)
            },
            onClickCreateRoom = { bookId ->
                val attemptId = onBoardingViewModel.selectGroupCreate(bookId)
                    ?: return@OnboardingScreen
                onBoardingViewModel.dismissDialog()
                navigateToOnboardingCreate(bookId, attemptId)
            },
            closeBottomSheet = onBoardingViewModel::closeBottomSheet,
        )
    }
}
