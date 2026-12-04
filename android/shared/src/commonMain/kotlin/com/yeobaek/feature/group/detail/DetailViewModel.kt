package com.yeobaek.feature.group.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.analytics.GroupExited
import com.yeobaek.core.analytics.MemberBlocked
import com.yeobaek.core.analytics.MemberUnblocked
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.model.GroupDetailModel
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.data.repository.UserRepository
import com.yeobaek.feature.group.detail.model.DetailBookUiModel
import com.yeobaek.feature.group.detail.model.GroupUiModel
import com.yeobaek.feature.group.detail.model.UserUiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

class DetailViewModel(
    private val userRepository: UserRepository,
    private val groupRepository: GroupRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {
    var uiState: DetailUiState by mutableStateOf(DetailUiState())
        private set
    private var groupLoadJob: Job? = null

    fun initGroupData(groupId: Long) {
        val keepContent = uiState.screenState is ScreenState.Success && uiState.groupUiModel.id == groupId
        uiState = uiState.copy(
            screenState = if (keepContent) ScreenState.Success else ScreenState.Loading("모임 정보를 \n가져오는 중입니다. . ."),
            refreshError = null,
        )

        groupLoadJob?.cancel()
        groupLoadJob = viewModelScope.launch {
            try {
                val groupDetail = groupRepository.getGroupDetail(
                    groupId = groupId,
                )
                uiState = uiState.copy(
                    bookUiModel = DetailBookUiModel(
                        uri = groupDetail.book.coverImageUrl,
                        title = groupDetail.book.title,
                        author = groupDetail.book.authors,
                        currentProgress = groupDetail.myProgress?.progressRate ?: 0,
                        genres = groupDetail.book.genres,
                        hashtags = groupDetail.book.hashtags,
                    ),
                    groupUiModel = groupDetail.toGroupUiModel(groupId),
                    screenState = ScreenState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.GROUP_DETAIL,
                        operation = CrashOperation.GROUP_DETAIL_LOADED,
                        bookId = groupDetail.book.bookId,
                        itemCount = groupDetail.members.size,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.GROUP_DETAIL_FAILED),
                )
                val error = e.apiError("모임 정보를 불러오지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    screenState = if (keepContent &&
                        error.canRetry
                    ) {
                        ScreenState.Success
                    } else {
                        ScreenState.Error(error.message, error.recovery)
                    },
                    refreshError = error.takeIf { keepContent && it.canRetry },
                )
            }
        }
    }

    fun refreshMembers(groupId: Long) {
        if (uiState.screenState != ScreenState.Success) {
            initGroupData(groupId)
            return
        }
        groupLoadJob?.cancel()
        groupLoadJob = viewModelScope.launch {
            try {
                val detail = groupRepository.getGroupDetail(groupId)
                uiState = uiState.copy(groupUiModel = detail.toGroupUiModel(groupId), refreshError = null)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                crashReporter.recordException(exception, crashContext(CrashOperation.GROUP_DETAIL_FAILED))
                val error = exception.apiError("모임 정보를 새로고침하지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    screenState = if (error.canRetry) {
                        ScreenState.Success
                    } else {
                        ScreenState.Error(
                            error.message,
                            error.recovery,
                        )
                    },
                    refreshError = error.takeIf { it.canRetry },
                )
            }
        }
    }

    private fun GroupDetailModel.toGroupUiModel(groupId: Long): GroupUiModel = GroupUiModel(
        id = groupId,
        name = name,
        groupCode = joinCode,
        users = members.map { member ->
            UserUiModel(id = member.id, name = member.nickname, itsMe = member.mine, blocked = member.blocked)
        },
    )

    fun exitGroup(
        groupId: Long,
    ) {
        if (uiState.exitState is ExitState.Loading || uiState.exitState is ExitState.Success) return

        uiState = uiState.copy(
            exitState = ExitState.Loading,
        )

        viewModelScope.launch {
            try {
                groupRepository.exitGroup(groupId = groupId)
                uiState = uiState.copy(
                    exitState = ExitState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = crashContext(CrashOperation.GROUP_EXIT_SUCCEEDED),
                )
                analyticsTracker.track(GroupExited(groupId = groupId, result = EventResult.SUCCESS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.GROUP_EXIT_FAILED),
                )
                analyticsTracker.track(GroupExited(groupId = groupId, result = EventResult.FAILURE))
                uiState = uiState.copy(
                    exitState = ExitState.Failure(e.apiError("모임에서 나가지 못했어요. 다시 시도해 주세요.").message),
                )
            }
        }
    }

    fun blockUser(otherUserId: Int) {
        if (uiState.blockState is BlockState.Loading || uiState.unBlockState is UnBlockState.Loading) return

        uiState = uiState.copy(
            blockState = BlockState.Loading,
        )
        viewModelScope.launch {
            try {
                userRepository.blockUser(otherUserId)
                uiState = uiState.copy(
                    blockState = BlockState.Success,
                )
                analyticsTracker.track(
                    MemberBlocked(groupId = uiState.groupUiModel.id, result = EventResult.SUCCESS),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.MEMBER_BLOCK_FAILED),
                )
                analyticsTracker.track(
                    MemberBlocked(groupId = uiState.groupUiModel.id, result = EventResult.FAILURE),
                )
                uiState = uiState.copy(
                    blockState = BlockState.Failure(e.apiError("사용자를 차단하지 못했어요. 다시 시도해 주세요.").message),
                )
            }
        }
    }

    fun unBlockUser(otherUserId: Int) {
        if (uiState.unBlockState is UnBlockState.Loading || uiState.blockState is BlockState.Loading) return

        uiState = uiState.copy(
            unBlockState = UnBlockState.Loading,
        )

        viewModelScope.launch {
            try {
                userRepository.unBlockUser(otherUserId)
                uiState = uiState.copy(
                    unBlockState = UnBlockState.Success,
                )
                analyticsTracker.track(
                    MemberUnblocked(groupId = uiState.groupUiModel.id, result = EventResult.SUCCESS),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.MEMBER_UNBLOCK_FAILED),
                )
                analyticsTracker.track(
                    MemberUnblocked(groupId = uiState.groupUiModel.id, result = EventResult.FAILURE),
                )
                uiState = uiState.copy(
                    unBlockState = UnBlockState.Failure(e.apiError("차단을 해제하지 못했어요. 다시 시도해 주세요.").message),
                )
            }
        }
    }

    private fun crashContext(operation: CrashOperation) = CrashContext(
        screen = TrackedScreen.GROUP_DETAIL,
        operation = operation,
    )

    companion object {
        fun detailViewModelFactory(
            userRepository: UserRepository,
            groupRepository: GroupRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                DetailViewModel(
                    userRepository = userRepository,
                    groupRepository = groupRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                )
            }
        }
    }
}

sealed class ExitState {
    data object Idle : ExitState()
    data object Loading : ExitState()
    data object Success : ExitState()
    data class Failure(val message: String) : ExitState()
}

sealed class BlockState {
    data object Idle : BlockState()
    data object Loading : BlockState()
    data object Success : BlockState()
    data class Failure(val message: String) : BlockState()
}

sealed class UnBlockState {
    data object Idle : UnBlockState()
    data object Loading : UnBlockState()
    data object Success : UnBlockState()
    data class Failure(val message: String) : UnBlockState()
}
