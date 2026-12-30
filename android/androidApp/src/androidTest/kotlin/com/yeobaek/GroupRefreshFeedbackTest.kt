package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.data.model.BookSummaryModel
import com.yeobaek.data.model.GroupDetailModel
import com.yeobaek.data.model.GroupModel
import com.yeobaek.data.model.MemberModel
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.group.detail.DetailScreen
import com.yeobaek.feature.group.detail.DetailViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class GroupRefreshFeedbackTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun repeatedMemberRefreshFailureShowsAnotherSnackbarAfterDismissal() {
        val repository = Groups()
        val app = rule.activity.application as YeobaekApplication
        lateinit var vm: DetailViewModel
        rule.runOnUiThread {
            vm = ViewModelProvider(
                rule.activity,
                viewModelFactory {
                    initializer {
                        DetailViewModel(
                            app.appContainer.userRepository,
                            repository,
                            app.appContainer.crashReporter,
                            app.appContainer.analyticsTracker,
                            app.appContainer.aiParticipantRepository,
                        )
                    }
                },
            )[DetailViewModel::class.java]
            vm.initGroupData(5)
        }
        rule.setContent {
            YeobaekTheme {
                DetailScreen(
                    uiState = vm.uiState,
                    onInviteCodeCopy = {}, onExitRequest = {}, onBackClick = {}, onReadClick = {},
                    onExitClick = {}, onBlockUser = {}, onUnBlockUser = {}, navigateToHome = {},
                    onRetry = { vm.initGroupData(5) },
                    onRefreshErrorShown = vm::dismissRefreshError,
                )
            }
        }
        rule.waitUntil(5_000) { vm.uiState.screenState == ScreenState.Success }
        rule.runOnIdle {
            repository.fail = true
            vm.refreshMembers(5)
        }
        rule.onNodeWithText(ERROR_MESSAGE).assertIsDisplayed()
        rule.onNodeWithText("데미안").assertIsDisplayed()
        rule.onNodeWithContentDescription("초대코드 복사").performClick()
        rule.onNodeWithText(ERROR_MESSAGE).assertDoesNotExist()
        rule.runOnIdle { assertNull(vm.uiState.refreshError) }

        rule.runOnIdle { vm.refreshMembers(5) }
        rule.onNodeWithText(ERROR_MESSAGE).assertIsDisplayed()
        rule.onNodeWithText("데미안").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").performClick()
        rule.onNodeWithText(ERROR_MESSAGE).assertIsDisplayed()
        rule.runOnIdle { repository.fail = false }
        rule.onNodeWithText("다시 시도").performClick()
        rule.waitForIdle()
        rule.onNodeWithText(ERROR_MESSAGE).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(5, repository.calls)
            assertEquals(ScreenState.Success, vm.uiState.screenState)
            assertNull(vm.uiState.refreshError)
        }
    }

    private class Groups : GroupRepository {
        var fail = false
        var calls = 0

        override suspend fun getGroupDetail(groupId: Long): GroupDetailModel {
            calls++
            if (fail) throw ApiException(ApiFailureKind.CONNECTION)
            return GroupDetailModel(
                book = BookSummaryModel(listOf("헤르만 헤세"), 1, 10, "데미안", null),
                groupId = groupId,
                joinCode = "BOOK42",
                members = listOf(MemberModel(7, true, "독자", false)),
                myProgress = null,
                name = "독서 모임",
            )
        }
        override suspend fun getGroups(): List<GroupModel> = error("Unused")
        override suspend fun createGroup(groupName: String, bookId: Long) = error("Unused")
        override suspend fun joinGroup(joinCode: String) = error("Unused")
        override suspend fun exitGroup(groupId: Long) = error("Unused")
    }

    private companion object {
        const val ERROR_MESSAGE = "인터넷 연결을 확인한 뒤 다시 시도해 주세요."
    }
}
