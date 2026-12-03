package com.yeobaek.feature.home

import android.shared.generated.resources.Res
import android.shared.generated.resources.ic_person_circle
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.analytics.BookSearchEnd
import com.yeobaek.core.analytics.BookSearchEntryPoint
import com.yeobaek.core.analytics.BookSearchTracker
import com.yeobaek.core.analytics.HomeReadingSpace
import com.yeobaek.core.analytics.HomeReadingTabSelected
import com.yeobaek.core.analytics.KeyboardDismissTrigger
import com.yeobaek.core.analytics.KeyboardField
import com.yeobaek.core.analytics.PublicRoomEntryPoint
import com.yeobaek.core.analytics.PublicRoomListEnd
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.TrackBookSearch
import com.yeobaek.core.common.rememberKeyboardDismissal
import com.yeobaek.core.designsystem.component.ApiErrorContent
import com.yeobaek.core.designsystem.component.LoadingContent
import com.yeobaek.core.designsystem.theme.YeobaekSerif
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.home.component.CurrentlyGroupSection
import com.yeobaek.feature.home.component.CurrentlyReadingBookSection
import com.yeobaek.feature.home.component.GroupFabMenu
import com.yeobaek.feature.home.component.GroupTab
import com.yeobaek.feature.home.component.GroupTabBar
import com.yeobaek.feature.home.component.PublicGroupSection
import com.yeobaek.feature.home.model.PublicRoomBookUiModel
import com.yeobaek.feature.reader.ReaderTarget
import org.jetbrains.compose.resources.painterResource

@Composable
fun HomeScreen(
    appName: String,
    uiState: HomeUiState,
    navigateToJoin: () -> Unit,
    navigateToDetail: (Long) -> Unit,
    navigateToCreate: () -> Unit,
    navigateToReader: (ReaderTarget) -> Unit,
    onPublicRoomClick: (PublicRoomBookUiModel, PublicRoomEntryPoint, String?) -> Unit,
    navigateToMyPage: () -> Unit,
    updatePublicRoomSearchTextValue: (String) -> Unit,
    modifier: Modifier = Modifier,
    onAnalyticsEvent: (AnalyticsEvent) -> Unit = {},
    onRetryRecent: () -> Unit = {},
    onRetryGroups: () -> Unit = {},
    onRetryPublicRooms: () -> Unit = {},
) {
    var selectedGroupTab by rememberSaveable(
        stateSaver = Saver(
            save = { tab -> tab.name },
            restore = { name -> GroupTab.valueOf(name) },
        ),
    ) {
        mutableStateOf(GroupTab.MyGroups)
    }
    val listVisitTracker = remember { PublicRoomListVisitTracker(onAnalyticsEvent) }
    val recentListVisit = remember { RecentPublicRoomListVisit(onAnalyticsEvent) }
    val searchTracker = remember {
        BookSearchTracker(BookSearchEntryPoint.PUBLIC_ROOM, onAnalyticsEvent).apply {
            queryChanged(uiState.publicRoomTab.searchTextValue.isNotBlank())
        }
    }
    var observationEpoch by remember { mutableIntStateOf(0) }
    TrackBookSearch(
        tracker = searchTracker,
        isVisible = selectedGroupTab == GroupTab.PublicRooms,
        resultVersion = searchTracker.queryVersion,
        resultCount = if (uiState.publicRoomTab.screenState is ScreenState.Success) {
            uiState.publicRoomTab.visiblePublicRooms.size + uiState.publicRoomTab.visibleVisitedPublicRooms.size
        } else {
            null
        },
        resultDebounceMillis = 300,
    )

    LifecycleEventEffect(Lifecycle.Event.ON_START) {
        observationEpoch++
    }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) {
        listVisitTracker.close(PublicRoomListEnd.BACKGROUND)
        recentListVisit.close()
    }

    LaunchedEffect(uiState.isMovePublicRoom) {
        if (uiState.isMovePublicRoom) {
            selectedGroupTab = GroupTab.PublicRooms
        }
    }

    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val keyboardDismissed = rememberKeyboardDismissal(
        KeyboardField.PUBLIC_ROOM_SEARCH.takeIf { selectedGroupTab == GroupTab.PublicRooms },
        onAnalyticsEvent,
    )
    val dismissKeyboardOnTap = if (selectedGroupTab == GroupTab.PublicRooms) {
        Modifier.pointerInput(focusManager, keyboardController, keyboardDismissed) {
            detectTapGestures {
                keyboardDismissed(KeyboardDismissTrigger.OUTSIDE_TAP)
                focusManager.clearFocus()
                keyboardController?.hide()
            }
        }
    } else {
        Modifier
    }
    val isSelectedTabLoading = when (selectedGroupTab) {
        GroupTab.MyGroups -> uiState.screenState is ScreenState.Loading
        GroupTab.PublicRooms -> uiState.publicRoomTab.screenState is ScreenState.Loading
    }
    Box(modifier.fillMaxSize()) {
        Scaffold(
            modifier = Modifier.fillMaxSize().then(dismissKeyboardOnTap),
            topBar = {
                AppTitle(
                    title = appName,
                    navigateToMyPage = {
                        searchTracker.close(BookSearchEnd.NAVIGATION)
                        listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                        navigateToMyPage()
                    },
                )
            },
            floatingActionButton = {
                GroupFabMenu(
                    navigateToJoin = {
                        searchTracker.close(BookSearchEnd.NAVIGATION)
                        listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                        navigateToJoin()
                    },
                    navigateToCreate = {
                        searchTracker.close(BookSearchEnd.NAVIGATION)
                        listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                        navigateToCreate()
                    },
                )
            },
        ) { innerPadding ->
            Column(
                modifier = Modifier.padding(innerPadding).fillMaxSize(),
            ) {
                uiState.currentlyReadingBookUiModel?.let { book ->
                    CurrentlyReadingBookSection(
                        bookUiModel = book,
                        navigateToReader = { target ->
                            searchTracker.close(BookSearchEnd.NAVIGATION)
                            listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                            navigateToReader(target)
                        },
                        modifier = Modifier.padding(
                            start = 16.dp,
                            end = 16.dp,
                            top = 8.dp,
                            bottom = 16.dp,
                        ),
                    )
                }
                val recentError =
                    uiState.recentError ?: (uiState.currentlyBookState as? CurrentlyBookState.Error)?.let {
                        ApiErrorUi(it.message, it.recovery)
                    }
                if (recentError != null) ApiErrorContent(recentError, onRetry = onRetryRecent)
                GroupTabBar(
                    selectedTab = selectedGroupTab,
                    onTabSelected = { tab ->
                        if (tab != selectedGroupTab) {
                            if (selectedGroupTab == GroupTab.PublicRooms) {
                                searchTracker.close(BookSearchEnd.TAB_SWITCH)
                                listVisitTracker.close(PublicRoomListEnd.TAB_SWITCH)
                                recentListVisit.close()
                            }
                            selectedGroupTab = tab
                            onAnalyticsEvent(
                                HomeReadingTabSelected(
                                    if (tab == GroupTab.PublicRooms) {
                                        HomeReadingSpace.PUBLIC_ROOM
                                    } else {
                                        HomeReadingSpace.GROUP
                                    },
                                ),
                            )
                        }
                    },
                    modifier = Modifier.padding(horizontal = 16.dp),
                )
                Spacer(modifier = Modifier.height(16.dp))
                when (selectedGroupTab) {
                    GroupTab.MyGroups -> {
                        if (uiState.screenState is ScreenState.Error) {
                            ApiErrorContent(
                                ApiErrorUi(uiState.screenState.message, uiState.screenState.recovery),
                                onRetry = onRetryGroups,
                            )
                        } else if (uiState.screenState !is ScreenState.Loading) {
                            uiState.groupsError?.let { ApiErrorContent(it, onRetry = onRetryGroups) }
                            CurrentlyGroupSection(
                                groupUiModelList = uiState.groups,
                                emptyMessage = "모임을 만들거나 참여해 보세요!",
                                navigateToDetail = { groupId ->
                                    searchTracker.close(BookSearchEnd.NAVIGATION)
                                    listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                                    navigateToDetail(groupId)
                                },
                                modifier = Modifier.padding(horizontal = 16.dp),
                            )
                        }
                    }

                    GroupTab.PublicRooms -> PublicGroupSection(
                        uiState = uiState.publicRoomTab,
                        onRetry = onRetryPublicRooms,
                        updateSearchTextValue = { value ->
                            if (value != uiState.publicRoomTab.searchTextValue) {
                                searchTracker.queryChanged(value.isNotBlank())
                                updatePublicRoomSearchTextValue(value)
                            }
                        },
                        onPublicRoomClick = { publicRoom, entryPoint ->
                            searchTracker.resultsShown(
                                searchTracker.queryVersion,
                                uiState.publicRoomTab.visiblePublicRooms.size +
                                    uiState.publicRoomTab.visibleVisitedPublicRooms.size,
                            )
                            searchTracker.bookSelected()
                            val listVisitId = if (entryPoint == PublicRoomEntryPoint.ROOM_LIST) {
                                val rooms = uiState.publicRoomTab.visiblePublicRooms
                                val selectedPosition =
                                    rooms.indexOfFirst { it.publicRoomId == publicRoom.publicRoomId } + 1
                                listVisitTracker.observe(rooms.size, selectedPosition.takeIf { it > 0 })
                                listVisitTracker.selectRoom()
                            } else {
                                listVisitTracker.close(PublicRoomListEnd.NAVIGATION)
                                recentListVisit.id
                            }
                            onPublicRoomClick(publicRoom, entryPoint, listVisitId)
                        },
                        onListObserved = listVisitTracker::observe,
                        onListUserScrolled = listVisitTracker::onUserScrolled,
                        observationEpoch = observationEpoch,
                        recentListVisit = recentListVisit,
                        modifier = Modifier.padding(horizontal = 16.dp),
                    )
                }
            }
        }
        if (isSelectedTabLoading) {
            LoadingContent(Modifier.align(Alignment.Center))
        }
    }
}

@Composable
private fun AppTitle(
    title: String,
    navigateToMyPage: () -> Unit,
    modifier: Modifier = Modifier,
) {
    TopAppBar(
        title = {
            Text(
                text = title,
                style = MaterialTheme.typography.headlineLarge.copy(
                    fontFamily = YeobaekSerif,
                ),
            )
        },
        actions = {
            IconButton(
                onClick = {
                    navigateToMyPage()
                },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painter = painterResource(Res.drawable.ic_person_circle),
                    contentDescription = "사용자 프로필 아이콘",
                    modifier = Modifier.size(25.dp),
                )
            }
        },
        modifier = modifier.fillMaxWidth(),
        colors = TopAppBarDefaults.topAppBarColors(
            containerColor = MaterialTheme.colorScheme.background,
        ),

    )
}

@Preview(showBackground = true, name = "리더홈화면")
@Composable
private fun HomeScreenPreview() {
    YeobaekTheme {
        HomeScreen(
            appName = "여백",
            uiState = HomeUiState(),
            navigateToJoin = {},
            navigateToDetail = {},
            navigateToCreate = {},
            navigateToReader = {},
            onPublicRoomClick = { _, _, _ -> },
            navigateToMyPage = {},
            updatePublicRoomSearchTextValue = {},
        )
    }
}
