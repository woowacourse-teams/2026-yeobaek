package com.yeobaek.feature.group.create

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.apiError
import com.yeobaek.data.repository.GroupRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

internal class GroupCreationController(
    private val groups: GroupRepository,
    private val savedState: GroupCreationSavedState,
    private val scope: CoroutineScope,
) {
    var state by mutableStateOf(savedState.restore())
        private set

    fun canEditName(): Boolean = state != CreateState.Loading && state != CreateState.Success

    fun inputChanged() {
        val failure = state as? CreateState.Failure ?: return
        if (failure.error.recovery != ApiRecovery.CHECK_RESULT) transition(CreateState.Idle)
    }

    fun submit(name: String, bookId: Long, onStarted: () -> Unit, onFinished: (Exception?) -> Unit) {
        if (!state.canSubmit) return
        transition(CreateState.Loading)
        onStarted()
        scope.launch {
            try {
                groups.createGroup(name, bookId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                val error = failure.apiError(
                    "모임을 만들지 못했어요. 다시 시도해 주세요.",
                    checkCreationResult = true,
                    inputRequest = true,
                )
                transition(CreateState.Failure(error))
                onFinished(failure)
                return@launch
            }
            transition(CreateState.Success)
            onFinished(null)
        }
    }

    private fun transition(next: CreateState) {
        savedState.save(next)
        state = next
    }
}
