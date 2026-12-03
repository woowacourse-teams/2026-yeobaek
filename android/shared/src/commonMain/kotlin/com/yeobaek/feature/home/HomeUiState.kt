package com.yeobaek.feature.home

import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.ScreenState
import com.yeobaek.feature.home.model.CurrentlyReadingBookUiModel
import com.yeobaek.feature.home.model.GroupUiModel
import com.yeobaek.feature.home.model.PublicRoomBookUiModel

data class HomeUiState(
    val recentError: ApiErrorUi? = null,
    val groupsError: ApiErrorUi? = null,
    val currentlyReadingBookUiModel: CurrentlyReadingBookUiModel? = null,
    val groups: List<GroupUiModel> = emptyList(),
    val isMovePublicRoom: Boolean = false,
    val publicRoomTab: PublicRoomTabUiState = PublicRoomTabUiState(),
    val screenState: ScreenState = ScreenState.Loading(""),
    val currentlyBookState: CurrentlyBookState = CurrentlyBookState.Idle,
) {
    val isLoadingComplete: Boolean
        get() = screenState !is ScreenState.Loading &&
            publicRoomTab.screenState !is ScreenState.Loading &&
            currentlyBookState !is CurrentlyBookState.Idle &&
            currentlyBookState !is CurrentlyBookState.Loading
}

sealed class CurrentlyBookState {
    object Idle : CurrentlyBookState()
    object Loading : CurrentlyBookState()
    object Success : CurrentlyBookState()
    data class Error(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : CurrentlyBookState()
}

data class PublicRoomTabUiState(
    val refreshError: ApiErrorUi? = null,
    val visitedPublicRooms: List<PublicRoomBookUiModel> = emptyList(),
    val publicRooms: List<PublicRoomBookUiModel> = emptyList(),
    val searchTextValue: String = "",
    val screenState: ScreenState = ScreenState.Loading("공개방 정보를 불러오는 중입니다."),
) {
    val visibleVisitedPublicRooms: List<PublicRoomBookUiModel>
        get() = visitedPublicRooms.matching(searchTextValue)

    val visiblePublicRooms: List<PublicRoomBookUiModel>
        get() = publicRooms.matching(searchTextValue)
}

private fun List<PublicRoomBookUiModel>.matching(searchText: String): List<PublicRoomBookUiModel> {
    val keyword = searchText.trim()
    if (keyword.isEmpty()) return this

    return filter { room ->
        room.title.contains(keyword, ignoreCase = true) ||
            room.authors.contains(keyword, ignoreCase = true)
    }
}
