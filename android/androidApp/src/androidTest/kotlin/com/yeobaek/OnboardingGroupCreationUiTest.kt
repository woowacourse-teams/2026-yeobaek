package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.onboarding.create.CreateGroupScreen
import com.yeobaek.feature.onboarding.create.CreateGroupUiState
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class OnboardingGroupCreationUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun resultCheckNavigatesWithoutCompletingOnboardingOrSubmittingAgain() {
        val state = mutableStateOf<CreateState>(CreateState.Failure(ApiErrorUi("결과 확인 필요", ApiRecovery.CHECK_RESULT)))
        val actions = mutableListOf<String>()
        rule.setContent {
            YeobaekTheme {
                CreateGroupScreen(
                    uiState = CreateGroupUiState(groupName = "독서 모임", createGroupState = state.value),
                    onClickBack = { actions += "back" },
                    selectOtherBook = {},
                    onValueChangeGroupName = {},
                    onClickCreateGroup = { actions += "submit" },
                    onCreated = { actions += "created" },
                    onCheckResult = { actions += "check" },
                )
            }
        }
        rule.onNodeWithText("목록에서 확인").performClick()
        rule.runOnIdle {
            assertEquals(listOf("check"), actions)
            state.value = CreateState.Failure(ApiErrorUi("이전 화면에서 확인", ApiRecovery.GO_BACK))
        }
        rule.onNodeWithText("돌아가기").performClick()
        rule.runOnIdle {
            assertEquals(listOf("check", "back"), actions)
            state.value = CreateState.Success
        }
        rule.runOnIdle { assertEquals(listOf("check", "back", "created"), actions) }
    }
}
