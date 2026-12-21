package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.group.create.GroupCreationController
import com.yeobaek.feature.group.create.GroupCreationSavedState
import com.yeobaek.reader.ReaderTestRepositories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class GroupCreationControllerTest {
    @Test
    fun inFlightCreationRequiresResultCheckWhenRestoredBeforeResponse() = runTest {
        var posts = 0
        val response = CompletableDeferred<Unit>()
        val groups = object : GroupRepository by ReaderTestRepositories() {
            override suspend fun createGroup(groupName: String, bookId: Long) {
                posts++
                response.await()
            }
        }
        val saved = SavedStateHandle()
        val original = GroupCreationController(groups, GroupCreationSavedState(saved), backgroundScope)
        original.submit("독서 모임", 11, {}) {}
        runCurrent()
        assertEquals(CreateState.Loading, original.state)

        val snapshot = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
        val restored = GroupCreationController(groups, GroupCreationSavedState(snapshot), backgroundScope)
        assertEquals(ApiRecovery.CHECK_RESULT, assertIs<CreateState.Failure>(restored.state).error.recovery)
        restored.submit("독서 모임", 11, {}) {}
        runCurrent()
        assertEquals(1, posts)

        response.complete(Unit)
        runCurrent()
        assertEquals(CreateState.Success, original.state)
    }

    @Test
    fun rejectedInputRequiresCorrectionAndConfirmedCreationCannotBeRepeated() = runTest {
        val names = mutableListOf<String>()
        val groups = object : GroupRepository by ReaderTestRepositories() {
            override suspend fun createGroup(groupName: String, bookId: Long) {
                names += groupName
                if (names.size == 1) throw ApiException(ApiFailureKind.REJECTED, 400, "INVALID_REQUEST")
            }
        }
        val store = GroupCreationSavedState(SavedStateHandle())
        val controller = GroupCreationController(groups, store, backgroundScope)
        controller.submit("원래 이름", 11, {}) {}
        runCurrent()
        assertEquals(ApiRecovery.EDIT_INPUT, assertIs<CreateState.Failure>(controller.state).error.recovery)
        controller.submit("원래 이름", 11, {}) {}
        controller.inputChanged()
        controller.submit("수정한 이름", 11, {}) {}
        runCurrent()
        assertEquals(CreateState.Success, controller.state)

        val restored = GroupCreationController(groups, store, backgroundScope)
        restored.submit("수정한 이름", 11, {}) {}
        runCurrent()
        assertEquals(CreateState.Success, restored.state)
        assertEquals(listOf("원래 이름", "수정한 이름"), names)
    }

    @Test
    fun previousSavedMessageRestoresTheResultCheckUsingCurrentCopy() {
        val saved = SavedStateHandle(mapOf("groupCreate.checkResultMessage" to "old UI copy"))
        val error = assertIs<CreateState.Failure>(GroupCreationSavedState(saved).restore()).error
        assertEquals(ApiRecovery.CHECK_RESULT, error.recovery)
        assertNotEquals("old UI copy", error.message)
    }
}
