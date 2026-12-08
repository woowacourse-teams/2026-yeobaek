package com.yeobaek

import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.model.RecentReadingModel
import com.yeobaek.data.model.UserModel
import com.yeobaek.data.repository.InvalidNicknameException
import com.yeobaek.data.repository.UserRepository
import com.yeobaek.feature.nickname.NicknameUpdateState
import com.yeobaek.feature.nickname.NicknameViewModel
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class NicknameViewModelTest {
    @Test
    fun updatingUsesServerNicknameWithoutCompletingSignUp() = runTest {
        withViewModel { vm, repository ->
            repository.result = UserModel(id = 7, name = "서버닉네임")
            vm.onNicknameValueChange("새닉네임")
            vm.updateNickname()

            assertIs<NicknameUpdateState.Loading>(vm.uiState.nicknameUpdateState)
            assertFalse(vm.uiState.isEnabled)
            runCurrent()

            assertEquals(listOf("새닉네임"), repository.requests)
            assertEquals("서버닉네임", vm.uiState.nicknameValue)
            assertIs<NicknameUpdateState.Success>(vm.uiState.nicknameUpdateState)
            assertFalse(vm.uiState.successNicknameSet)
        }
    }

    @Test
    fun repeatedTapsAndInputChangesCannotStartAnotherPendingUpdate() = runTest {
        withViewModel { vm, repository ->
            val gate = CompletableDeferred<Unit>()
            repository.beforeUpdate = { gate.await() }
            vm.onNicknameValueChange("새닉네임")
            vm.updateNickname()
            vm.updateNickname()
            runCurrent()

            vm.onNicknameValueChange("다른닉네임")
            vm.updateNickname()
            runCurrent()

            assertEquals(listOf("새닉네임"), repository.requests)
            assertEquals("새닉네임", vm.uiState.nicknameValue)
            assertFalse(vm.uiState.isEnabled)

            gate.complete(Unit)
            runCurrent()
            vm.updateNickname()
            runCurrent()
            assertEquals(1, repository.requests.size)
        }
    }

    @Test
    fun failedUpdateKeepsInputAndAllowsRetry() = runTest {
        withViewModel { vm, repository ->
            repository.failure = IllegalStateException("변경 실패")
            vm.onNicknameValueChange("새닉네임")
            vm.updateNickname()
            runCurrent()

            assertEquals("새닉네임", vm.uiState.nicknameValue)
            assertEquals(
                "닉네임을 변경하지 못했어요. 다시 시도해 주세요.",
                assertIs<NicknameUpdateState.Failure>(vm.uiState.nicknameUpdateState).message,
            )
            assertTrue(vm.uiState.isEnabled)
            assertFalse(vm.uiState.successNicknameSet)

            repository.failure = null
            vm.updateNickname()
            runCurrent()

            assertEquals(listOf("새닉네임", "새닉네임"), repository.requests)
            assertIs<NicknameUpdateState.Success>(vm.uiState.nicknameUpdateState)
        }
    }

    @Test
    fun blankNicknameDoesNotSendRequest() = runTest {
        for (initialNickname in listOf(null, "기존닉네임")) {
            withViewModel(initialNickname) { vm, repository ->
                vm.onNicknameValueChange("새닉네임")
                for (blank in listOf("", "   ")) {
                    vm.onNicknameValueChange(blank)
                    assertEquals(initialNickname == null, vm.uiState.isEnabled)
                    if (initialNickname == null) vm.setNickname() else vm.updateNickname()
                    runCurrent()

                    assertTrue(repository.requests.isEmpty())
                    assertFalse(vm.uiState.nicknameState)
                    assertIs<NicknameUpdateState.Idle>(vm.uiState.nicknameUpdateState)
                }
            }
        }
    }

    @Test
    fun canceledUpdateDoesNotBecomeFailureOrSignUpSuccess() = runTest {
        withViewModel { vm, repository ->
            repository.failure = CancellationException("canceled")
            vm.onNicknameValueChange("새닉네임")
            vm.updateNickname()
            runCurrent()

            assertIs<NicknameUpdateState.Loading>(vm.uiState.nicknameUpdateState)
            assertFalse(vm.uiState.successNicknameSet)
        }
    }

    @Test
    fun nicknameRejectedByServerRequiresCorrectingInput() = runTest {
        withViewModel(initialNickname = "조밀") { vm, repository ->
            repository.failure = InvalidNicknameException()
            vm.onNicknameValueChange("엘리")
            vm.updateNickname()
            runCurrent()

            assertFalse(vm.uiState.nicknameState)
            assertFalse(vm.uiState.isEnabled)
            assertEquals("엘리", vm.uiState.nicknameValue)

            vm.onNicknameValueChange("다른이름")
            assertTrue(vm.uiState.nicknameState)
            assertTrue(vm.uiState.isEnabled)
            assertIs<NicknameUpdateState.Idle>(vm.uiState.nicknameUpdateState)
        }
    }

    @Test
    fun currentNicknameStartsDisabledAndRestoringItDisablesSubmission() = runTest {
        withViewModel(initialNickname = "조밀") { vm, repository ->
            assertEquals("조밀", vm.uiState.nicknameValue)
            assertFalse(vm.uiState.isEnabled)
            vm.updateNickname()
            runCurrent()
            assertTrue(repository.requests.isEmpty())

            vm.onNicknameValueChange("엘리")
            assertTrue(vm.uiState.isEnabled)
            vm.onNicknameValueChange("조밀")
            assertFalse(vm.uiState.isEnabled)
        }
    }

    @Test
    fun tooLongNicknameIsRejectedAndCanBeCorrected() = runTest {
        withViewModel(initialNickname = "조밀") { vm, repository ->
            vm.onNicknameValueChange("가".repeat(21))
            vm.updateNickname()
            runCurrent()
            assertFalse(vm.uiState.nicknameState)
            assertFalse(vm.uiState.isEnabled)
            assertTrue(repository.requests.isEmpty())

            vm.onNicknameValueChange("엘리")
            assertTrue(vm.uiState.nicknameState)
            assertTrue(vm.uiState.isEnabled)
            vm.updateNickname()
            runCurrent()
            assertEquals(listOf("엘리"), repository.requests)
        }
    }

    @Test
    fun signupConnectionFailureKeepsValidInputAndCanBeSubmittedAgain() = runTest {
        withViewModel { vm, repository ->
            repository.failure = ApiException(ApiFailureKind.CONNECTION)
            vm.onNicknameValueChange("새닉네임")
            vm.setNickname()
            vm.setNickname()
            vm.onNicknameValueChange("")
            assertEquals("새닉네임", vm.uiState.nicknameValue)
            assertFalse(vm.uiState.isEnabled)
            runCurrent()
            assertEquals(listOf("새닉네임"), repository.requests)
            assertTrue(vm.uiState.nicknameState)
            assertTrue(vm.uiState.isEnabled)
            assertFalse(vm.uiState.successNicknameSet)
            assertEquals("새닉네임", vm.uiState.nicknameValue)
            assertTrue(vm.uiState.error!!.message.contains("인터넷"))
            repository.failure = null
            vm.setNickname()
            runCurrent()
            assertTrue(vm.uiState.successNicknameSet)
            assertEquals(2, repository.requests.size)
        }
    }

    @Test
    fun duplicateNicknameHasItsOwnMessageAndRequiresEditing() = runTest {
        withViewModel { vm, repository ->
            repository.failure = ApiException(ApiFailureKind.REJECTED, 400, "DUPLICATE_NICKNAME")
            vm.onNicknameValueChange("사용중인이름")
            vm.setNickname()
            runCurrent()
            assertFalse(vm.uiState.nicknameState)
            assertFalse(vm.uiState.isEnabled)
            assertTrue(vm.uiState.error!!.message.contains("이미 사용 중"))
            vm.onNicknameValueChange("다른이름")
            assertEquals(null, vm.uiState.error)
            assertTrue(vm.uiState.isEnabled)
        }
    }

    private suspend fun TestScope.withViewModel(
        initialNickname: String? = null,
        block: suspend (NicknameViewModel, FakeUserRepository) -> Unit,
    ) {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val repository = FakeUserRepository()
            val vm = NicknameViewModel(
                userRepository = repository,
                crashReporter = CrashReporter(isDebug = true, sink = TestCrashSink),
                analyticsTracker = AnalyticsTracker(NoOpAnalyticsClient),
                initialNickname = initialNickname,
            )
            store.put("nickname", vm)
            block(vm, repository)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private object TestCrashSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) = Unit
    }

    private class FakeUserRepository : UserRepository {
        val requests = mutableListOf<String>()
        var result = UserModel(id = 7, name = "새닉네임")
        var failure: Exception? = null
        var beforeUpdate: suspend () -> Unit = {}

        override suspend fun updateNickname(nickname: String): UserModel {
            requests.add(nickname)
            beforeUpdate()
            failure?.let { throw it }
            return result
        }

        override suspend fun setUserData(nickname: String): UserModel {
            requests.add(nickname)
            beforeUpdate()
            failure?.let { throw it }
            return result
        }
        override suspend fun getRecentReading(): RecentReadingModel? = null
        override suspend fun getUserId(): Int = 7
        override suspend fun getUsername(): String = "기존닉네임"
        override suspend fun deleteAccount() = Unit
        override suspend fun blockUser(userId: Int) = Unit
        override suspend fun unBlockUser(userId: Int) = Unit
    }
}
