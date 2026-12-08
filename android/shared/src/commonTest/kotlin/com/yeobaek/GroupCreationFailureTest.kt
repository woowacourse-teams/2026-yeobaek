package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.onboarding.create.CreateGroupViewModel
import com.yeobaek.reader.ReaderTestRepositories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class GroupCreationFailureTest {
    @Test
    fun onboardingRestoresInputAndPreventsResubmissionAfterUncertainCreation() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        var requests = 0
        val repositories = ReaderTestRepositories()
        val repository = object : GroupRepository by repositories {
            override suspend fun createGroup(groupName: String, bookId: Long) {
                requests++
                throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }
        val saved = SavedStateHandle()
        fun newModel(handle: SavedStateHandle) = CreateGroupViewModel(
            bookId = 11,
            attemptId = "creation-test",
            groupRepository = repository,
            bookRepository = repositories,
            analyticsTracker = AnalyticsTracker(NoOpAnalyticsClient),
            crashReporter = CrashReporter(true, sink = QuietCrashSink),
            savedStateHandle = handle,
        )
        try {
            val vm = newModel(saved)
            store.put("create", vm)
            vm.updateGroupNameValue("독서 모임")
            vm.createGroup()
            vm.createGroup()
            runCurrent()
            assertEquals(1, requests)
            assertEquals("독서 모임", vm.uiState.groupName)
            assertEquals(
                ApiRecovery.CHECK_RESULT,
                assertIs<CreateState.Failure>(vm.uiState.createGroupState).error.recovery,
            )
            val snapshot = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
            store.clear()
            val restored = newModel(snapshot)
            store.put("create", restored)
            assertEquals("독서 모임", restored.uiState.groupName)
            assertEquals(
                ApiRecovery.CHECK_RESULT,
                assertIs<CreateState.Failure>(restored.uiState.createGroupState).error.recovery,
            )
            restored.updateGroupNameValue("수정한 모임")
            restored.createGroup()
            runCurrent()
            assertEquals(1, requests)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private object QuietCrashSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) = Unit
    }
}
