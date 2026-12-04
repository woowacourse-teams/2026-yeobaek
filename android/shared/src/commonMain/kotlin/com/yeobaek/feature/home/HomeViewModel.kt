package com.yeobaek.feature.home

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.data.repository.PublicRoomRepository
import com.yeobaek.data.repository.UserRepository
import com.yeobaek.feature.home.model.GroupUiModel
import com.yeobaek.feature.home.model.toCurrentlyReadingBookUiModel
import com.yeobaek.feature.home.model.toUiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch

class HomeViewModel(
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val publicRoomRepository: PublicRoomRepository,
    private val crashReporter: CrashReporter,
) : ViewModel() {
    var uiState by mutableStateOf(HomeUiState())
        private set

    private var recentLoading = false
    private var groupsLoading = false
    private var publicRoomsLoading = false

    fun initCurrentlyBook() {
        if (recentLoading) return
        recentLoading = true
        val keepContent = uiState.currentlyBookState is CurrentlyBookState.Success
        uiState = uiState.copy(
            currentlyBookState = if (keepContent) uiState.currentlyBookState else CurrentlyBookState.Loading,
            recentError = null,
        )

        viewModelScope.launch {
            try {
                val recentReading = userRepository.getRecentReading()
                val currentlyReadingBook = recentReading?.toCurrentlyReadingBookUiModel()

                uiState = uiState.copy(
                    currentlyReadingBookUiModel = currentlyReadingBook,
                    currentlyBookState = CurrentlyBookState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.HOME,
                        operation = CrashOperation.HOME_LAST_READING_LOADED,
                        bookId = currentlyReadingBook?.bookId,
                        itemCount = if (currentlyReadingBook == null) 0 else 1,
                    ),
                )
            } catch (e: io.ktor.utils.io.CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.HOME_LAST_READING_FAILED),
                )
                val error = e.apiError("최근 읽은 책을 불러오지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    currentlyReadingBookUiModel = if (keepContent &&
                        error.canRetry
                    ) {
                        uiState.currentlyReadingBookUiModel
                    } else {
                        null
                    },
                    currentlyBookState = if (keepContent && error.canRetry) {
                        CurrentlyBookState.Success
                    } else {
                        CurrentlyBookState.Error(
                            error.message,
                            error.recovery,
                        )
                    },
                    recentError = error,
                )
            } finally {
                recentLoading = false
            }
        }
    }

    fun initGroups() {
        if (groupsLoading) return
        groupsLoading = true
        val keepContent = uiState.screenState is ScreenState.Success
        uiState = uiState.copy(
            screenState = if (keepContent) ScreenState.Success else ScreenState.Loading("모임 정보를 불러오는 중입니다. . ."),
            groupsError = null,
        )
        viewModelScope.launch {
            try {
                val groups = groupRepository.getGroups()

                uiState = uiState.copy(
                    groups = groups.map {
                        GroupUiModel(
                            groupId = it.clubId,
                            uri = it.book.coverImageUrl,
                            title = it.book.title,
                            groupName = it.name,
                            groupCount = it.memberCount,
                            genres = it.book.genres,
                            hashtags = it.book.hashtags,
                        )
                    },
                    screenState = ScreenState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.HOME,
                        operation = CrashOperation.HOME_GROUPS_LOADED,
                        itemCount = groups.size,
                    ),
                )
                updateMovePublicRoomIfReady()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.HOME_GROUPS_FAILED),
                )
                val error = e.apiError("모임 목록을 불러오지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    screenState = if (keepContent && error.canRetry) {
                        ScreenState.Success
                    } else {
                        ScreenState.Error(
                            error.message,
                            error.recovery,
                        )
                    },
                    groupsError = error,
                )
            } finally {
                groupsLoading = false
            }
        }
    }

    fun initPublicRooms() {
        if (publicRoomsLoading) return
        publicRoomsLoading = true
        val keepContent = uiState.publicRoomTab.screenState is ScreenState.Success
        uiState = uiState.copy(
            publicRoomTab = uiState.publicRoomTab.copy(
                screenState = if (keepContent) ScreenState.Success else ScreenState.Loading("공개방 정보를 불러오는 중입니다."),
                refreshError = null,
            ),
        )
        viewModelScope.launch {
            try {
                val (visitedPublicRooms, publicRooms) = coroutineScope {
                    val visitedPublicRooms = async {
                        publicRoomRepository.getVisitedPublicRooms()
                    }
                    val publicRooms = async {
                        publicRoomRepository.getPublicRooms()
                    }

                    visitedPublicRooms.await() to publicRooms.await()
                }

                uiState = uiState.copy(
                    publicRoomTab = uiState.publicRoomTab.copy(
                        visitedPublicRooms = visitedPublicRooms.map { it.publicRoom.toUiModel() },
                        publicRooms = publicRooms.map { it.toUiModel() },
                        screenState = ScreenState.Success,
                    ),
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.HOME,
                        operation = CrashOperation.HOME_PUBLIC_ROOMS_LOADED,
                        itemCount = publicRooms.size,
                    ),
                )
                updateMovePublicRoomIfReady()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.HOME_PUBLIC_ROOMS_FAILED),
                )
                val error = e.apiError("공개방 목록을 불러오지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    publicRoomTab = uiState.publicRoomTab.copy(
                        screenState = if (keepContent && error.canRetry) {
                            ScreenState.Success
                        } else {
                            ScreenState.Error(
                                error.message,
                                error.recovery,
                            )
                        },
                        refreshError = error,
                    ),
                )
            } finally {
                publicRoomsLoading = false
            }
        }
    }

    fun updatePublicRoomSearchTextValue(value: String) {
        if (value == uiState.publicRoomTab.searchTextValue) return

        uiState = uiState.copy(
            publicRoomTab = uiState.publicRoomTab.copy(searchTextValue = value),
        )
    }

    private fun updateMovePublicRoomIfReady() {
        val isGroupsLoaded = uiState.screenState is ScreenState.Success
        val isPublicRoomsLoaded =
            uiState.publicRoomTab.screenState is ScreenState.Success

        if (!isGroupsLoaded || !isPublicRoomsLoaded) return

        uiState = uiState.copy(
            isMovePublicRoom =
                uiState.groups.isEmpty() &&
                    uiState.publicRoomTab.visitedPublicRooms.isNotEmpty(),
        )
    }
    companion object {
        fun homeViewModelFactory(
            userRepository: UserRepository,
            groupRepository: GroupRepository,
            publicRoomRepository: PublicRoomRepository,
            crashReporter: CrashReporter,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                HomeViewModel(
                    userRepository = userRepository,
                    groupRepository = groupRepository,
                    publicRoomRepository = publicRoomRepository,
                    crashReporter = crashReporter,
                )
            }
        }
    }

    private fun crashContext(operation: CrashOperation) = CrashContext(
        screen = TrackedScreen.HOME,
        operation = operation,
    )
}
