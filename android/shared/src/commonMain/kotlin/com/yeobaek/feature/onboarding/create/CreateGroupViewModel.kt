package com.yeobaek.feature.onboarding.create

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
import com.yeobaek.core.analytics.InvalidReason
import com.yeobaek.core.analytics.ReadingOnboardingGroupCreateAbandoned
import com.yeobaek.core.analytics.ReadingOnboardingGroupCreateSubmitted
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.onboarding.create.model.toUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class CreateGroupViewModel(
    private val bookId: Long,
    private val attemptId: String,
    private val groupRepository: GroupRepository,
    private val bookRepository: BookRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {
    var uiState by mutableStateOf(CreateGroupUiState())
        private set

    fun initSelectBook(bookId: Long) {
        if (uiState.initSelectBookState is InitSelectBookState.Loading) return
        uiState = uiState.copy(
            initSelectBookState = InitSelectBookState.Loading,
        )
        viewModelScope.launch {
            try {
                val book = bookRepository.getBook(bookId)
                uiState = uiState.copy(
                    selectBookUiModel = book.toUiModel(),
                    initSelectBookState = InitSelectBookState.Success,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = createContext(CrashOperation.ONBOARDING_SELECTED_BOOK_LOAD_FAILED),
                )
                uiState =
                    uiState.copy(
                        initSelectBookState = e.apiError("선택한 책을 불러오지 못했어요. 다시 시도해 주세요.").let {
                            InitSelectBookState.Failure(it.message, it.recovery)
                        },
                    )
            }
        }
    }

    fun updateGroupNameValue(groupName: String) {
        if (uiState.createGroupState is CreateGroupState.Loading ||
            uiState.createGroupState is CreateGroupState.Success
        ) {
            return
        }
        uiState = uiState.copy(
            groupName = groupName.take(20),
            isGroupNameValid = groupName.isNotBlank(),
            createGroupState = if ((uiState.createGroupState as? CreateGroupState.Failure)?.recovery ==
                ApiRecovery.CHECK_RESULT
            ) {
                uiState.createGroupState
            } else {
                CreateGroupState.Idle
            },
        )
    }

    fun checkGroupName(): Boolean = uiState.groupName.isNotBlank()

    fun createGroup() {
        if ((uiState.createGroupState as? CreateGroupState.Failure)?.recovery == ApiRecovery.CHECK_RESULT) return

        if (!checkGroupName()) {
            analyticsTracker.track(
                ReadingOnboardingGroupCreateSubmitted(
                    bookId,
                    attemptId,
                    EventResult.INVALID,
                    InvalidReason.NAME_BLANK,
                ),
            )
            uiState = uiState.copy(
                isGroupNameValid = false,
            )
            return
        }
        if (
            uiState.createGroupState is CreateGroupState.Loading ||
            uiState.createGroupState is CreateGroupState.Success
        ) {
            return
        }

        val groupName = uiState.groupName
        uiState = uiState.copy(createGroupState = CreateGroupState.Loading)
        crashReporter.track(
            level = CrashLogLevel.INFO,
            context = createContext(CrashOperation.GROUP_CREATE_STARTED),
        )

        viewModelScope.launch {
            try {
                groupRepository.createGroup(
                    groupName = groupName,
                    bookId = bookId,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = createContext(CrashOperation.GROUP_CREATE_SUCCEEDED),
                )
                analyticsTracker.track(
                    ReadingOnboardingGroupCreateSubmitted(bookId, attemptId, EventResult.SUCCESS),
                )
                uiState = uiState.copy(createGroupState = CreateGroupState.Success)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = createContext(CrashOperation.GROUP_CREATE_FAILED),
                )
                analyticsTracker.track(
                    ReadingOnboardingGroupCreateSubmitted(bookId, attemptId, EventResult.FAILURE),
                )
                val error = e.apiError("모임을 만들지 못했어요. 다시 시도해 주세요.", checkCreationResult = true, inputRequest = true)
                uiState = uiState.copy(createGroupState = CreateGroupState.Failure(error.message, error.recovery))
            }
        }
    }

    fun abandon() {
        if (uiState.createGroupState is CreateGroupState.Success) return
        analyticsTracker.track(
            ReadingOnboardingGroupCreateAbandoned(bookId, attemptId, uiState.groupName.isNotBlank()),
        )
    }

    private fun createContext(operation: CrashOperation) = CrashContext(
        screen = TrackedScreen.ONBOARDING_CREATE,
        operation = operation,
        bookId = bookId,
        readingSpace = "group",
    )

    companion object {
        fun createGroupViewModelFactory(
            bookId: Long,
            attemptId: String,
            groupRepository: GroupRepository,
            bookRepository: BookRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CreateGroupViewModel(
                    bookId = bookId,
                    attemptId = attemptId,
                    groupRepository = groupRepository,
                    bookRepository = bookRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                )
            }
        }
    }
}

sealed class InitSelectBookState {
    data object Idle : InitSelectBookState()
    data object Loading : InitSelectBookState()
    data object Success : InitSelectBookState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : InitSelectBookState()
}

sealed class CreateGroupState {
    data object Idle : CreateGroupState()
    data object Loading : CreateGroupState()
    data object Success : CreateGroupState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : CreateGroupState()
}
