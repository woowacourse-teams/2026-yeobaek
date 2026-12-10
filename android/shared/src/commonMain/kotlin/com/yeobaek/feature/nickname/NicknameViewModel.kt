package com.yeobaek.feature.nickname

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
import com.yeobaek.core.analytics.NicknameChangeAbandoned
import com.yeobaek.core.analytics.NicknameChangeSubmitted
import com.yeobaek.core.analytics.NicknameSubmitted
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.InvalidNicknameException
import com.yeobaek.data.repository.UserRepository
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

class NicknameViewModel(
    private val userRepository: UserRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
    private val initialNickname: String? = null,
) : ViewModel() {
    var uiState by mutableStateOf(
        NicknameUiState(
            nicknameValue = initialNickname.orEmpty(),
            isEnabled = initialNickname == null,
        ),
    )
        private set

    fun onNicknameValueChange(inputValue: String) {
        if (uiState.nicknameUpdateState is NicknameUpdateState.Loading ||
            uiState.nicknameUpdateState is NicknameUpdateState.Success
        ) {
            return
        }

        uiState = uiState.copy(
            nicknameValue = inputValue,
            nicknameState = inputValue.length <= MAX_NICKNAME_LENGTH,
            error = null,
            isEnabled =
                inputValue.length <= MAX_NICKNAME_LENGTH &&
                    (initialNickname == null || (inputValue.isNotBlank() && inputValue != initialNickname)),
            nicknameUpdateState = NicknameUpdateState.Idle,
        )
    }

    fun checkNickname() {
        uiState = uiState.copy(
            nicknameState = uiState.nicknameValue.isNotBlank() && uiState.nicknameValue.length <= MAX_NICKNAME_LENGTH,
        )
    }

    fun setNickname() {
        if (uiState.nicknameUpdateState is NicknameUpdateState.Loading || uiState.successNicknameSet) return
        if (uiState.error?.recovery == ApiRecovery.EDIT_INPUT) return
        checkNickname()
        if (!uiState.nicknameState) {
            analyticsTracker.track(
                NicknameSubmitted(
                    result = EventResult.INVALID,
                    reason = if (uiState.nicknameValue.isBlank()) {
                        InvalidReason.NICKNAME_BLANK
                    } else {
                        InvalidReason.NICKNAME_TOO_LONG
                    },
                ),
            )
            return
        }

        val nickname = uiState.nicknameValue
        uiState = uiState.copy(isEnabled = false, nicknameUpdateState = NicknameUpdateState.Loading, error = null)
        crashReporter.track(
            level = CrashLogLevel.INFO,
            context = crashContext(CrashOperation.NICKNAME_SUBMIT_STARTED),
        )

        viewModelScope.launch {
            try {
                userRepository.setUserData(nickname)
                uiState = uiState.copy(
                    isEnabled = true,
                    successNicknameSet = true,
                    nicknameUpdateState = NicknameUpdateState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = crashContext(CrashOperation.NICKNAME_SUBMIT_SUCCEEDED),
                )
                analyticsTracker.track(NicknameSubmitted(result = EventResult.SUCCESS))
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.NICKNAME_SUBMIT_FAILED),
                )
                analyticsTracker.track(NicknameSubmitted(result = EventResult.FAILURE))
                val error = nicknameError(e, "닉네임을 등록하지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    isEnabled = error.canRetry,
                    nicknameState = error.recovery != ApiRecovery.EDIT_INPUT,
                    successNicknameSet = false,
                    error = error,
                    nicknameUpdateState = NicknameUpdateState.Failure(error.message),
                )
            }
        }
    }

    fun updateNickname() {
        if (uiState.error?.recovery == ApiRecovery.EDIT_INPUT) return
        if (uiState.nicknameUpdateState is NicknameUpdateState.Loading ||
            uiState.nicknameUpdateState is NicknameUpdateState.Success
        ) {
            return
        }

        checkNickname()
        if (uiState.nicknameValue.length > MAX_NICKNAME_LENGTH) {
            uiState = uiState.copy(nicknameState = false, isEnabled = false)
        }
        val nickname = uiState.nicknameValue
        if (nickname == initialNickname) return
        if (!uiState.nicknameState) {
            val reason = if (nickname.isBlank()) InvalidReason.NICKNAME_BLANK else InvalidReason.NICKNAME_TOO_LONG
            analyticsTracker.track(NicknameChangeSubmitted(EventResult.INVALID, nickname.length, reason))
            return
        }

        uiState = uiState.copy(
            isEnabled = false,
            nicknameUpdateState = NicknameUpdateState.Loading,
            error = null,
        )

        viewModelScope.launch {
            try {
                val updatedUser = userRepository.updateNickname(nickname)
                uiState = uiState.copy(
                    nicknameValue = updatedUser.name,
                    nicknameUpdateState = NicknameUpdateState.Success,
                )
                analyticsTracker.track(NicknameChangeSubmitted(EventResult.SUCCESS, nickname.length))
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                analyticsTracker.track(NicknameChangeSubmitted(EventResult.FAILURE, nickname.length))
                val error = nicknameError(exception, "닉네임을 변경하지 못했어요. 다시 시도해 주세요.")
                uiState = uiState.copy(
                    isEnabled = error.canRetry,
                    nicknameState = error.recovery != ApiRecovery.EDIT_INPUT,
                    nicknameUpdateState = NicknameUpdateState.Failure(error.message),
                    error = error,
                )
            }
        }
    }

    private fun nicknameError(exception: Exception, fallback: String): ApiErrorUi =
        if (exception is InvalidNicknameException) {
            ApiErrorUi("허용하지 않는 닉네임입니다. 다시 입력해주세요.", ApiRecovery.EDIT_INPUT)
        } else {
            exception.apiError(fallback, inputRequest = true)
        }

    fun abandonChange() {
        analyticsTracker.track(
            NicknameChangeAbandoned(
                hasChanges = uiState.nicknameValue != initialNickname,
                nicknameLength = uiState.nicknameValue.length,
            ),
        )
    }

    companion object {
        fun nicknameViewModelFactory(
            userRepository: UserRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
            initialNickname: String? = null,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                NicknameViewModel(
                    userRepository = userRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                    initialNickname = initialNickname,
                )
            }
        }

        private const val MAX_NICKNAME_LENGTH = 20
    }

    private fun crashContext(operation: CrashOperation) = CrashContext(
        screen = TrackedScreen.NICKNAME,
        operation = operation,
    )
}
