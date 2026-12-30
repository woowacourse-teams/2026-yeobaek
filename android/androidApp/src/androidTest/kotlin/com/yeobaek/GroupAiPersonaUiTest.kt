package com.yeobaek

import android.content.pm.ActivityInfo
import android.content.res.Configuration
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.DeviceConfigurationOverride
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.WindowSize
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.test.espresso.Espresso.pressBack
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.BookSummaryModel
import com.yeobaek.data.model.GroupDetailModel
import com.yeobaek.data.model.GroupModel
import com.yeobaek.data.model.InvitableAiPersona
import com.yeobaek.data.repository.AiParticipantRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.group.detail.DetailScreen
import com.yeobaek.feature.group.detail.DetailViewModel
import com.yeobaek.feature.group.detail.GroupAiAction
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalTestApi::class)
class GroupAiPersonaUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private lateinit var model: DetailViewModel

    @Test
    fun portraitCanInviteAndExpelAiFromGroupDetail() {
        inviteAndExpelAi(windowSize = DpSize(400.dp, 840.dp), scrollToActions = false)
    }

    @Test
    fun shortPortraitCanScrollToInviteAndExpelAiFromGroupDetail() {
        inviteAndExpelAi(windowSize = DpSize(360.dp, 640.dp), scrollToActions = true)
    }

    @Test
    fun landscapeCanScrollToInviteAndExpelAiFromGroupDetail() {
        rule.activityRule.scenario.onActivity { it.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE }
        rule.waitUntil(5_000) {
            rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        rule.activityRule.scenario.onActivity { it.enableEdgeToEdge() }
        inviteAndExpelAi(windowSize = null, scrollToActions = true)
    }

    private fun inviteAndExpelAi(windowSize: DpSize?, scrollToActions: Boolean) {
        val ai = AiParticipants()
        showDetail(ai = ai, windowSize = windowSize)
        rule.onNodeWithText("읽기 시작").assertIsDisplayed()

        val invite = rule.onNodeWithText("초대하기")
        if (scrollToActions) invite.performScrollTo()
        rule.onNodeWithText("함께 읽을 AI").assertIsDisplayed()
        openInvite()
        val persona = rule.onNodeWithText(HOLMES.name).assertIsDisplayed()
        if (scrollToActions) {
            val visible = persona.getBoundsInRoot()
            val row = persona.getUnclippedBoundsInRoot()
            val visibleHeight = visible.bottom - visible.top
            val rowHeight = row.bottom - row.top
            assertTrue("The invite row is clipped to $visibleHeight of $rowHeight", visibleHeight >= rowHeight - 1.dp)
        }
        persona.performClick()
        rule.onNodeWithTag("aiInviteSubmit").performClick()

        val participantMenu = rule.onNodeWithContentDescription("${HOLMES.name} 메뉴")
        val participantsHeading = rule.onNodeWithText("참여한 사용자")
        if (scrollToActions) {
            val feedback = rule.onNodeWithText("${HOLMES.name}를 모임에 초대했어요")
            feedback.assertIsDisplayed()
            rule.mainClock.advanceTimeBy(10_000)
            feedback.assertDoesNotExist()
            participantsHeading.performScrollTo()
            rule.onNode(hasScrollAction() and hasAnyDescendant(hasText("함께 읽을 AI")))
                .performTouchInput { swipeUp() }
        }
        participantsHeading.assertIsDisplayed()
        participantMenu.assertIsDisplayed()
        openExpulsion(HOLMES.name)
        rule.onNodeWithText("이 AI가 남긴 댓글도 삭제").assertIsOff()
        rule.onNodeWithText("추방").performClick()

        participantMenu.assertDoesNotExist()
        rule.onNodeWithText("읽기 시작").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(listOf(3L), ai.invitedIds)
            assertEquals(listOf(12L to false), ai.expulsions)
        }
    }

    @Test
    fun groupWithoutAiShowsAnInviteEntryPoint() {
        val groups = showDetail()

        rule.onNodeWithText("함께 읽을 AI").assertIsDisplayed()
        rule.runOnIdle { assertEquals(1, groups.detailCalls) }
    }

    @Test
    fun searchesAndInvitesMultipleAiAcrossQueriesWithoutRefreshingTheClub() {
        val ai = AiParticipants()
        val groups = showDetail(ai = ai)
        openInvite()
        val search = rule.onNode(hasSetTextAction())
        search.performTextReplacement("홈즈")
        rule.onNodeWithText("설록 홈즈").performClick().assertIsOn()
        search.performTextReplacement("왓슨")
        rule.onNodeWithText("존 왓슨").performClick().assertIsOn()
        search.performTextReplacement("다시 없는 이름")
        rule.onNodeWithText("검색 결과가 없어요").assertIsDisplayed()
        rule.onNodeWithTag("aiInviteSubmit").assertIsDisplayed()
        search.performTextReplacement("")
        rule.onNodeWithText("설록 홈즈").assertIsOn()
        rule.onNodeWithText("존 왓슨").assertIsOn()
        rule.onNodeWithTag("aiInviteSubmit").assertIsEnabled().performClick()

        rule.onNodeWithText("AI 2명을 모임에 초대했어요").assertIsDisplayed()
        rule.onNodeWithText("설록 홈즈").assertIsDisplayed()
        rule.onNodeWithText("존 왓슨").assertIsDisplayed()
        rule.onNodeWithText("2명").assertIsDisplayed()
        rule.runOnIdle {
            assertEquals(1, ai.invitableCalls)
            assertEquals(listOf(3L, 4L), ai.invitedIds)
            assertEquals(1, groups.detailCalls)
        }
    }

    @Test
    fun partialInvitationAppliesSuccessfulParticipantsAndClosesTheSheet() {
        val ai = AiParticipants(failedPersonaId = 4)
        val groups = showDetail(ai = ai)
        openInvite()
        rule.onNodeWithText("설록 홈즈").performClick()
        rule.onNodeWithText("존 왓슨").performClick()
        rule.onNodeWithTag("aiInviteSubmit").performClick()

        rule.onNodeWithText("함께 읽고 싶은 인물을 선택해 주세요.").assertDoesNotExist()
        rule.onNodeWithText("설록 홈즈").assertIsDisplayed()
        rule.onNodeWithText("존 왓슨").assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(3L, 4L), ai.invitedIds)
            assertEquals(1, groups.detailCalls)
        }
    }

    @Test
    fun submittingAnInviteTwiceWhileTheFirstIsPendingSendsOnlyOneRequest() {
        val pending = CompletableDeferred<Unit>()
        val ai = AiParticipants(inviteGate = pending)
        showDetail(ai = ai)
        openInvite()
        rule.onNodeWithText("설록 홈즈").performClick()
        rule.onNodeWithTag("aiInviteSubmit").performClick().assertIsNotEnabled()
        pressBack()
        rule.onNodeWithTag("aiInviteSubmit").assertIsNotEnabled()

        rule.runOnIdle {
            model.onAiAction(GroupAiAction.SubmitInvite)
            assertEquals(listOf(3L), ai.invitedIds)
            pending.complete(Unit)
        }

        rule.onNodeWithText("설록 홈즈를 모임에 초대했어요").assertIsDisplayed()
    }

    @Test
    fun aStaleDetailRefreshDoesNotUndoAnInvitationThatHasSucceeded() {
        val pendingRefresh = CompletableDeferred<Unit>()
        val groups = showDetail()
        rule.runOnIdle {
            groups.refreshGate = pendingRefresh
            model.refreshMembers(7)
        }
        rule.waitUntil(5_000) { groups.detailCalls == 2 }
        openInvite()
        rule.onNodeWithText("설록 홈즈").performClick()
        rule.onNodeWithTag("aiInviteSubmit").performClick()
        rule.onNodeWithText("설록 홈즈를 모임에 초대했어요").assertIsDisplayed()

        rule.runOnIdle { pendingRefresh.complete(Unit) }
        rule.waitForIdle()

        rule.onNodeWithText("설록 홈즈").assertIsDisplayed()
        rule.runOnIdle { assertEquals(2, groups.detailCalls) }
    }

    @Test
    fun expulsionDefaultsToKeepingCommentsAndReflectsBothOptions() {
        val ai = AiParticipants()
        val groups = showDetail(ai = ai, participants = listOf(HOLMES, WATSON))
        openExpulsion(HOLMES.name)
        rule.onNodeWithText("이 AI가 남긴 댓글도 삭제").assertIsOff()
        rule.onNodeWithText("추방").performClick()
        rule.onNodeWithText(HOLMES.name).assertDoesNotExist()

        openExpulsion(WATSON.name)
        val deleteComments = rule.onNodeWithText("이 AI가 남긴 댓글도 삭제")
        deleteComments.assertIsOff().performClick().assertIsOn()
        rule.onNodeWithText("삭제하고 추방").assertIsDisplayed()
        rule.onNodeWithText("취소").performClick()
        rule.runOnIdle { assertEquals(listOf(12L to false), ai.expulsions) }

        openExpulsion(WATSON.name)
        deleteComments.assertIsOff().performClick()
        rule.onNodeWithText("삭제하고 추방").performClick()
        rule.onNodeWithText(WATSON.name).assertDoesNotExist()
        rule.runOnIdle {
            assertEquals(listOf(12L to false, 13L to true), ai.expulsions)
            assertEquals(1, groups.detailCalls)
        }
    }

    private fun openInvite() {
        rule.onNodeWithText("초대하기").performClick()
        rule.onNodeWithText("함께 읽고 싶은 인물을 선택해 주세요.").assertIsDisplayed()
    }

    private fun openExpulsion(name: String) {
        rule.onNodeWithContentDescription("$name 메뉴").performClick()
        rule.onNodeWithText("추방").performClick()
    }

    private fun showDetail(
        ai: AiParticipants = AiParticipants(),
        participants: List<AiParticipantModel> = emptyList(),
        windowSize: DpSize? = null,
    ): Groups {
        val groups = Groups(participants)
        val app = rule.activity.application as YeobaekApplication
        rule.runOnUiThread {
            model = ViewModelProvider(
                rule.activity,
                viewModelFactory {
                    initializer {
                        DetailViewModel(
                            app.appContainer.userRepository,
                            groups,
                            app.appContainer.crashReporter,
                            app.appContainer.analyticsTracker,
                            ai,
                        )
                    }
                },
            )[DetailViewModel::class.java]
            model.initGroupData(7)
        }
        val content: @Composable () -> Unit = {
            YeobaekTheme {
                DetailScreen(
                    uiState = model.uiState,
                    onInviteCodeCopy = {},
                    onExitRequest = {},
                    onBackClick = {},
                    onReadClick = {},
                    onExitClick = {},
                    onBlockUser = {},
                    onUnBlockUser = {},
                    navigateToHome = {},
                    onAiAction = model::onAiAction,
                )
            }
        }
        rule.setContent {
            if (windowSize == null) {
                content()
            } else {
                DeviceConfigurationOverride(DeviceConfigurationOverride.WindowSize(windowSize), content)
            }
        }
        rule.waitUntil(5_000) { model.uiState.screenState == ScreenState.Success }
        return groups
    }

    private class Groups(private val participants: List<AiParticipantModel>) : GroupRepository {
        var detailCalls = 0
        var refreshGate: CompletableDeferred<Unit>? = null

        override suspend fun getGroupDetail(groupId: Long): GroupDetailModel {
            detailCalls++
            refreshGate?.await()
            return GroupDetailModel(
                book = BookSummaryModel(listOf("헤르만 헤세"), 1, 20, "데미안", null),
                groupId = groupId,
                joinCode = "BOOK42",
                members = emptyList(),
                myProgress = null,
                name = "독서 모임",
                aiParticipants = participants,
            )
        }

        override suspend fun getGroups(): List<GroupModel> = error("Not used")
        override suspend fun createGroup(groupName: String, bookId: Long): Unit = error("Not used")
        override suspend fun joinGroup(joinCode: String): Unit = error("Not used")
        override suspend fun exitGroup(groupId: Long): Unit = error("Not used")
    }

    private class AiParticipants(
        private val failedPersonaId: Long? = null,
        private val inviteGate: CompletableDeferred<Unit>? = null,
    ) : AiParticipantRepository {
        var invitableCalls = 0
        val invitedIds = mutableListOf<Long>()
        val expulsions = mutableListOf<Pair<Long, Boolean>>()

        override suspend fun getInvitablePersonas(clubId: Long): List<InvitableAiPersona> {
            invitableCalls++
            return listOf(InvitableAiPersona(3, HOLMES.name, null), InvitableAiPersona(4, WATSON.name, null))
        }

        override suspend fun invitePersona(clubId: Long, personaId: Long): AiParticipantModel {
            invitedIds += personaId
            inviteGate?.await()
            if (personaId == failedPersonaId) throw ApiException(ApiFailureKind.SERVER, 500)
            return when (personaId) {
                3L -> HOLMES
                4L -> WATSON
                else -> error("Unexpected persona: $personaId")
            }
        }

        override suspend fun expelParticipant(clubId: Long, aiParticipantId: Long, deleteComments: Boolean) {
            expulsions += aiParticipantId to deleteComments
        }
    }

    private companion object {
        val HOLMES = AiParticipantModel(12, "설록 홈즈", null)
        val WATSON = AiParticipantModel(13, "존 왓슨", null)
    }
}
