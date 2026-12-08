package com.yeobaek.feature.group.create

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.creationResultUncertainError

internal class GroupCreationSavedState(private val savedState: SavedStateHandle) {
    fun restore(): CreateState = when {
        savedState.get<String>(PHASE) == COMPLETED -> CreateState.Success

        savedState.get<String>(PHASE) == CHECK_RESULT || savedState.get<String>(LEGACY_MESSAGE) != null ->
            CreateState.Failure(creationResultUncertainError())

        else -> CreateState.Idle
    }

    fun save(state: CreateState) {
        val phase = when (state) {
            CreateState.Loading -> CHECK_RESULT
            CreateState.Success -> COMPLETED
            is CreateState.Failure -> CHECK_RESULT.takeIf { state.error.recovery == ApiRecovery.CHECK_RESULT }
            CreateState.Idle -> null
        }
        savedState[PHASE] = phase
        savedState.remove<String>(LEGACY_MESSAGE)
    }

    private companion object {
        const val PHASE = "groupCreate.phase"
        const val CHECK_RESULT = "check_result"
        const val COMPLETED = "completed"
        const val LEGACY_MESSAGE = "groupCreate.checkResultMessage"
    }
}
