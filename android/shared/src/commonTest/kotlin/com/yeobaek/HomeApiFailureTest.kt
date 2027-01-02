package com.yeobaek

import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.dto.Book
import com.yeobaek.data.model.GroupModel
import com.yeobaek.data.model.UserModel
import com.yeobaek.data.repository.AiParticipantRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.data.repository.UserRepository
import com.yeobaek.feature.group.detail.DetailViewModel
import com.yeobaek.feature.home.HomeViewModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.UnusedPublicRoomRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class HomeApiFailureTest {
    @Test
    fun retryRestoresGroupsAndRefreshFailureKeepsTheVisibleList() = runTest {
        withModels { home, _, repository ->
            repository.failure = ApiException(ApiFailureKind.CONNECTION)
            home.initGroups()
            home.initGroups()
            runCurrent()
            assertIs<ScreenState.Error>(home.uiState.screenState)
            assertEquals(1, repository.calls)
            repository.failure = null
            home.initGroups()
            runCurrent()
            val groups = home.uiState.groups
            assertEquals(1, groups.size)
            repository.failure = ApiException(ApiFailureKind.CONNECTION)
            home.initGroups()
            runCurrent()
            assertIs<ScreenState.Success>(home.uiState.screenState)
            assertEquals(groups, home.uiState.groups)
            assertNotNull(home.uiState.groupsError)
        }
    }

    @Test
    fun groupDetailRetriesTransientFailureButAccessLossReplacesTheDetail() = runTest {
        withModels { _, detail, repository ->
            detail.initGroupData(2)
            runCurrent()
            val book = detail.uiState.bookUiModel
            repository.failure = ApiException(ApiFailureKind.TIMEOUT)
            detail.initGroupData(2)
            runCurrent()
            assertIs<ScreenState.Success>(detail.uiState.screenState)
            assertEquals(book, detail.uiState.bookUiModel)
            assertNotNull(detail.uiState.refreshError)
            repository.failure = ApiException(ApiFailureKind.REJECTED, 403, "NOT_CLUB_MEMBER")
            detail.initGroupData(2)
            runCurrent()
            assertEquals(ApiRecovery.GO_BACK, assertIs<ScreenState.Error>(detail.uiState.screenState).error.recovery)
        }
    }

    private suspend fun TestScope.withModels(block: suspend (HomeViewModel, DetailViewModel, Groups) -> Unit) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val repository = Groups()
            val reporter = CrashReporter(isDebug = true, sink = QuietSink)
            val home = HomeViewModel(UnusedUser, repository, UnusedPublicRoomRepository, reporter)
            val detail = DetailViewModel(
                UnusedUser,
                repository,
                reporter,
                AnalyticsTracker(NoOpAnalyticsClient),
                UnusedAiParticipants,
            )
            store.put("home", home)
            store.put("detail", detail)
            block(home, detail, repository)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private class Groups : GroupRepository by ReaderTestRepositories() {
        var failure: Exception? = null
        var calls = 0
        override suspend fun getGroups(): List<GroupModel> {
            calls++
            failure?.let { throw it }
            return listOf(GroupModel(Book(listOf("Author"), 11, 100, "Book", null), 2, 1, null, "모임"))
        }
        override suspend fun getGroupDetail(groupId: Long) =
            failure?.let { throw it } ?: ReaderTestRepositories().getGroupDetail(groupId)
    }

    private object UnusedAiParticipants : AiParticipantRepository {
        override suspend fun getInvitablePersonas(clubId: Long) = error("Not used")
        override suspend fun invitePersona(clubId: Long, personaId: Long) = error("Not used")
        override suspend fun expelParticipant(clubId: Long, aiParticipantId: Long, deleteComments: Boolean) =
            error("Not used")
    }

    private object QuietSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) = Unit
    }

    private object UnusedUser : UserRepository {
        override suspend fun setUserData(nickname: String): UserModel = error("Unused")
        override suspend fun updateNickname(nickname: String): UserModel = error("Unused")
        override suspend fun getRecentReading() = null
        override suspend fun getUserId() = 7
        override suspend fun getUsername() = "Reader"
        override suspend fun deleteAccount() = Unit
        override suspend fun blockUser(userId: Int) = Unit
        override suspend fun unBlockUser(userId: Int) = Unit
    }
}
