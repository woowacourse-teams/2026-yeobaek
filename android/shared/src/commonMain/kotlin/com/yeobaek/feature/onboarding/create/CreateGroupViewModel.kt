package com.yeobaek.feature.onboarding.create

import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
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
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.group.create.GroupCreationController
import com.yeobaek.feature.group.create.GroupCreationSavedState
import com.yeobaek.feature.onboarding.create.model.toUiModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

class CreateGroupViewModel(
    private val bookId: Long,
    private val attemptId: String,
    groupRepository: GroupRepository,
    private val bookRepository: BookRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
    private val savedStateHandle: SavedStateHandle,
) : ViewModel() {
    private val creation = GroupCreationController(
        groupRepository, GroupCreationSavedState(savedStateHandle), viewModelScope,
    )
    private var form by mutableStateOf(
        CreateGroupUiState(groupName = savedStateHandle.get<String>(GROUP_NAME_KEY).orEmpty()),
    )
    val uiState by derivedStateOf { form.copy(createGroupState = creation.state) }

    fun initSelectBook(bookId: Long) {
        if (uiState.initSelectBookState is InitSelectBookState.Loading) return
        form = form.copy(
            initSelectBookState = InitSelectBookState.Loading,
        )
        viewModelScope.launch {
            try {
                val book = bookRepository.getBook(bookId)
                form = form.copy(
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
                form =
                    form.copy(
                        initSelectBookState = e.apiError("선택한 책을 불러오지 못했어요. 다시 시도해 주세요.").let {
                            InitSelectBookState.Failure(it.message, it.recovery)
                        },
                    )
            }
        }
    }

    fun updateGroupNameValue(groupName: String) {
        if (!creation.canEditName()) return
        creation.inputChanged()
        val name = groupName.take(20)
        savedStateHandle[GROUP_NAME_KEY] = name
        form = form.copy(groupName = name, isGroupNameValid = name.isNotBlank())
    }

    fun checkGroupName(): Boolean = uiState.groupName.isNotBlank()

    fun createGroup() {
        if (!checkGroupName()) {
            analyticsTracker.track(
                ReadingOnboardingGroupCreateSubmitted(
                    bookId,
                    attemptId,
                    EventResult.INVALID,
                    InvalidReason.NAME_BLANK,
                ),
            )
            form = form.copy(
                isGroupNameValid = false,
            )
            return
        }
        creation.submit(
            name = uiState.groupName,
            bookId = bookId,
            onStarted = {
                crashReporter.track(CrashLogLevel.INFO, createContext(CrashOperation.GROUP_CREATE_STARTED))
            },
        ) { failure ->
            if (failure == null) {
                crashReporter.track(CrashLogLevel.INFO, createContext(CrashOperation.GROUP_CREATE_SUCCEEDED))
            } else {
                crashReporter.recordException(failure, createContext(CrashOperation.GROUP_CREATE_FAILED))
            }
            analyticsTracker.track(
                ReadingOnboardingGroupCreateSubmitted(
                    bookId, attemptId, if (failure == null) EventResult.SUCCESS else EventResult.FAILURE,
                ),
            )
        }
    }

    fun abandon() {
        if (uiState.createGroupState is CreateState.Success) return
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
        private const val GROUP_NAME_KEY = "groupName"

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
                    savedStateHandle = createSavedStateHandle(),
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
