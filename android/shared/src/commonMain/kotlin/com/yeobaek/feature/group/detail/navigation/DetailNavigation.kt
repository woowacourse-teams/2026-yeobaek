package com.yeobaek.feature.group.detail.navigation

import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavController
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavOptions
import androidx.navigation.compose.composable
import androidx.navigation.toRoute
import com.yeobaek.core.analytics.GroupDetailOpened
import com.yeobaek.core.analytics.GroupExitRequested
import com.yeobaek.core.analytics.InviteCodeCopied
import com.yeobaek.core.analytics.InviteShareSubmitted
import com.yeobaek.core.analytics.ReaderOpened
import com.yeobaek.core.app.AppContainer
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.TrackScreen
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.notification.ClubJoinNotificationEffect
import com.yeobaek.feature.group.detail.BlockState
import com.yeobaek.feature.group.detail.DetailScreen
import com.yeobaek.feature.group.detail.DetailViewModel
import com.yeobaek.feature.group.detail.GroupNotificationViewModel
import com.yeobaek.feature.group.detail.UnBlockState
import kotlinx.serialization.Serializable

@Serializable
data class Detail(
    val groupId: Long,
    val notificationOpenId: String? = null,
)

fun NavController.navigateToDetail(
    groupId: Long,
    navOptions: NavOptions? = null,
) {
    navigate(
        route = Detail(groupId = groupId),
        navOptions = navOptions,
    )
}

fun NavGraphBuilder.detailNavGraph(
    appContainer: AppContainer,
    navigateToBack: (entryId: String) -> Unit,
    navigateToReader: (Long) -> Unit,
) {
    composable<Detail> { backStackEntry ->
        val route = backStackEntry.toRoute<Detail>()
        TrackScreen(
            crashReporter = appContainer.crashReporter,
            analyticsTracker = appContainer.analyticsTracker,
            screen = TrackedScreen.GROUP_DETAIL,
        )

        val detailViewModel: DetailViewModel = viewModel(
            factory = DetailViewModel.detailViewModelFactory(
                userRepository = appContainer.userRepository,
                groupRepository = appContainer.groupRepository,
                crashReporter = appContainer.crashReporter,
                analyticsTracker = appContainer.analyticsTracker,
                aiParticipantRepository = appContainer.aiParticipantRepository,
            ),
        )
        val groupNotificationViewModel = viewModel(key = "group-notification-${route.groupId}") {
            GroupNotificationViewModel(
                groupId = route.groupId,
                repository = appContainer.notificationRepository,
                memberId = appContainer.userPreferences.userId,
                installationId = appContainer.notificationInstallationId,
                trackEvent = { appContainer.analyticsTracker.track(it) },
            )
        }
        val notificationState by groupNotificationViewModel.uiState.collectAsStateWithLifecycle()
        val lifecycleState by backStackEntry.lifecycle.currentStateFlow.collectAsStateWithLifecycle()
        val notificationVisible = detailViewModel.uiState.screenState == ScreenState.Success &&
            notificationState.enabled != null &&
            lifecycleState == Lifecycle.State.RESUMED
        LaunchedEffect(notificationVisible) {
            if (notificationVisible) groupNotificationViewModel.onSettingVisible()
        }
        LaunchedEffect(
            route.groupId,
            route.notificationOpenId,
        ) {
            route.notificationOpenId?.let { openId ->
                appContainer.analyticsTracker.track(
                    GroupDetailOpened(route.groupId),
                    mapOf("notification_open_id" to openId, "entry_point" to "notification"),
                )
            }
            detailViewModel.initGroupData(groupId = route.groupId)
        }

        ClubJoinNotificationEffect(appContainer.notifications, route.groupId) {
            detailViewModel.refreshMembers(route.groupId)
        }

        LaunchedEffect(
            detailViewModel.uiState.blockState,
            detailViewModel.uiState.unBlockState,
        ) {
            if (detailViewModel.uiState.blockState is BlockState.Success) {
                detailViewModel.initGroupData(groupId = route.groupId)
            }
            if (detailViewModel.uiState.unBlockState is UnBlockState.Success) {
                detailViewModel.initGroupData(groupId = route.groupId)
            }
        }

        val navigateBack = { navigateToBack(backStackEntry.id) }
        DetailScreen(
            uiState = detailViewModel.uiState,
            onRetry = { detailViewModel.initGroupData(route.groupId) },
            onRefreshErrorShown = detailViewModel::dismissRefreshError,
            onAiAction = detailViewModel::onAiAction,
            notificationState = notificationState,
            onNotificationClick = groupNotificationViewModel::onNotificationClick,
            onNotificationErrorShown = groupNotificationViewModel::dismissError,
            onInviteCodeCopy = {
                appContainer.analyticsTracker.track(InviteCodeCopied(groupId = route.groupId))
            },
            onInviteShareSubmitted = { result, shareId ->
                appContainer.analyticsTracker.track(InviteShareSubmitted(route.groupId, result, shareId))
            },
            onBlockUser = { otherUserId ->
                detailViewModel.blockUser(otherUserId)
            },
            onUnBlockUser = { otherUserId ->
                detailViewModel.unBlockUser(otherUserId)
            },
            onExitRequest = {
                appContainer.analyticsTracker.track(GroupExitRequested(groupId = route.groupId))
            },
            onBackClick = navigateBack,
            onReadClick = {
                appContainer.analyticsTracker.track(
                    ReaderOpened(
                        groupId = route.groupId,
                        bookTitle = detailViewModel.uiState.bookUiModel.title,
                    ),
                )
                navigateToReader(route.groupId)
            },
            onExitClick = {
                detailViewModel.exitGroup(route.groupId)
            },
            navigateToHome = navigateBack,
        )
    }
}
