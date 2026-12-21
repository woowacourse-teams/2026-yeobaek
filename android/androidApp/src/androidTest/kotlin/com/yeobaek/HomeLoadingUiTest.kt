package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.core.common.ApiErrorUi
import com.yeobaek.core.common.ScreenState
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.home.HomeScreen
import com.yeobaek.feature.home.HomeUiState
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class HomeLoadingUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    private val progress = SemanticsMatcher.expectValue(
        SemanticsProperties.ProgressBarRangeInfo,
        ProgressBarRangeInfo.Indeterminate,
    )

    @Test
    fun showsHomeImmediatelyAndOnlyWaitsForSelectedTabAtFixedCenter() {
        val state = mutableStateOf(HomeUiState())
        var publicRetries = 0
        rule.setContent {
            YeobaekTheme {
                HomeScreen(
                    appName = "테스트 홈",
                    uiState = state.value,
                    navigateToJoin = {},
                    navigateToDetail = {},
                    navigateToCreate = {},
                    navigateToReader = {},
                    onPublicRoomClick = { _, _, _ -> },
                    navigateToMyPage = {},
                    updatePublicRoomSearchTextValue = {},
                    onRetryPublicRooms = {
                        publicRetries++
                        state.value = state.value.copy(
                            publicRoomTab = state.value.publicRoomTab.copy(screenState = ScreenState.Loading("")),
                        )
                    },
                )
            }
        }
        rule.onNodeWithText("테스트 홈").assertIsDisplayed()
        rule.onNodeWithText("내 모임").assertIsDisplayed()
        rule.onNodeWithText("공개방").assertIsDisplayed()
        rule.onNodeWithText("모임을 만들거나 참여해 보세요!").assertDoesNotExist()
        assertSingleCenteredProgress()
        capture("initial-home")

        rule.runOnIdle { state.value = state.value.copy(screenState = ScreenState.Success) }
        rule.onAllNodes(progress).assertCountEquals(0)
        rule.onNodeWithText("모임을 만들거나 참여해 보세요!").assertIsDisplayed()

        rule.onNodeWithText("공개방").performClick()
        assertSingleCenteredProgress()
        capture("public-room-loading")
        rule.runOnIdle {
            state.value = state.value.copy(
                publicRoomTab = state.value.publicRoomTab.copy(
                    screenState = ScreenState.Error(ApiErrorUi("공개방 조회 실패")),
                ),
            )
        }
        rule.onAllNodes(progress).assertCountEquals(0)
        rule.onNodeWithText("공개방 조회 실패").assertIsDisplayed()
        rule.onNodeWithText("다시 시도").performClick()
        assertEquals(1, publicRetries)
        assertSingleCenteredProgress()

        rule.runOnIdle {
            state.value = state.value.copy(
                publicRoomTab = state.value.publicRoomTab.copy(screenState = ScreenState.Success),
            )
        }
        rule.onAllNodes(progress).assertCountEquals(0)
        rule.onNodeWithText("내 모임").performClick()
        rule.onNodeWithText("모임을 만들거나 참여해 보세요!").assertIsDisplayed()
    }

    private fun assertSingleCenteredProgress() {
        rule.onAllNodes(progress).assertCountEquals(1)
        val center = rule.onNode(progress).fetchSemanticsNode().boundsInRoot.center
        val screenCenter = rule.onRoot().fetchSemanticsNode().boundsInRoot.center
        assertEquals(screenCenter.x, center.x, 1f)
        assertEquals(screenCenter.y, center.y, 1f)
    }

    private fun capture(name: String) {
        val directory = File(
            InstrumentationRegistry.getInstrumentation().targetContext.getExternalFilesDir(null),
            "home-loading-qa",
        ).apply { mkdirs() }
        File(directory, "$name.png").outputStream().use { stream ->
            rule.onRoot().captureToImage().asAndroidBitmap()
                .compress(android.graphics.Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}
