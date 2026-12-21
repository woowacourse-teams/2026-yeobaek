package com.yeobaek

import android.content.ContentValues
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.provider.MediaStore
import androidx.activity.ComponentActivity
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.lifecycle.Lifecycle
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.core.analytics.AnalyticsEvent
import com.yeobaek.core.common.ExternalLinkOpener
import com.yeobaek.core.common.rememberExternalLinkOpener
import com.yeobaek.core.designsystem.theme.YeobaekTheme
import com.yeobaek.feature.mypage.MyPageScreen
import com.yeobaek.feature.mypage.MyPageUiState
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class MyPageSupportUiTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun inquiryOpensYeobaekChannelWithoutLeavingMyPageState() {
        val requests = mutableListOf<String>()
        show(ExternalLinkOpener { url -> requests += url; true })

        rule.onNodeWithText("1:1 문의").performScrollTo()
        rule.onNodeWithText("카카오톡으로 문의할 수 있어요").assertIsDisplayed()
        val guide = rule.onNodeWithText("가이드").fetchSemanticsNode().boundsInRoot
        val inquiry = rule.onNodeWithText("1:1 문의").fetchSemanticsNode().boundsInRoot
        val deleteAccount = rule.onNodeWithText("회원 탈퇴").fetchSemanticsNode().boundsInRoot
        assertTrue(guide.bottom < inquiry.top && inquiry.bottom < deleteAccount.top)
        capture("support-mypage")
        rule.onNodeWithText("1:1 문의").assertIsEnabled().performClick()

        rule.runOnIdle {
            assertEquals(listOf("https://pf.kakao.com/_zYxbxmX/chat"), requests)
        }
        rule.onNodeWithText("마이페이지").assertIsDisplayed()
        rule.onNodeWithText("조밀").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("회원 탈퇴").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun failedOpenShowsMessageAndCanRetry() {
        var requests = 0
        val events = mutableListOf<AnalyticsEvent>()
        show(
            linkOpener = ExternalLinkOpener {
                when (++requests) {
                    1 -> false
                    2 -> error("External activity unavailable")
                    else -> true
                }
            },
            onSupportEvent = { events += it },
        )

        repeat(2) {
            rule.onNodeWithText("1:1 문의").performClick()
            rule.onNodeWithText("문의 창구를 열지 못했어요. 다시 시도해 주세요.").assertIsDisplayed()
            rule.onNodeWithText("1:1 문의").assertIsEnabled()
        }
        capture("support-open-failed")
        rule.onNodeWithText("1:1 문의").performClick()

        rule.runOnIdle {
            assertEquals(3, requests)
            val attempts = events.chunked(2)
            assertEquals(3, attempts.size)
            assertEquals(3, attempts.map { it.first().properties["attempt_id"] }.distinct().size)
            attempts.zip(listOf("not_opened", "unexpected_exception", null)).forEach { (pair, reason) ->
                val (click, result) = pair
                assertEquals("support_inquiry_clicked", click.name)
                assertEquals("support_link_open_result", result.name)
                val id = click.properties["attempt_id"] as String
                assertTrue(id.isNotBlank())
                assertEquals(mapOf("attempt_id" to id, "entry_point" to "my_page"), click.properties)
                val expected = click.properties + ("result" to if (reason == null) "success" else "failure")
                assertEquals(if (reason == null) expected else expected + ("reason" to reason), result.properties)
            }
        }
        rule.onNodeWithText("문의 창구를 열지 못했어요. 다시 시도해 주세요.").assertDoesNotExist()
        rule.onNodeWithText("마이페이지").assertIsDisplayed()
    }

    @Test
    fun pendingOpenBlocksDuplicateRequestsAndAllowsNextRequestAfterResult() {
        val result = CompletableDeferred<Boolean>()
        var requests = 0
        val events = mutableListOf<AnalyticsEvent>()
        show(linkOpener = ExternalLinkOpener { requests++; result.await() }, onSupportEvent = { events += it })

        rule.onNodeWithText("1:1 문의").performClick()
        rule.onNodeWithText("1:1 문의").assertIsNotEnabled().performClick()
        rule.runOnIdle {
            assertEquals(1, requests)
            assertEquals(listOf("support_inquiry_clicked"), events.map { it.name })
            result.complete(true)
        }
        rule.onNodeWithText("1:1 문의").assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(2, requests) }
    }

    @Test
    fun cancellationLeavesOnlyClickAndAllowsRetry() {
        var requests = 0
        val events = mutableListOf<AnalyticsEvent>()
        show(
            linkOpener = ExternalLinkOpener {
                if (++requests == 1) throw CancellationException()
                true
            },
            onSupportEvent = { events += it },
        )

        rule.onNodeWithText("1:1 문의").performClick()
        rule.runOnIdle { assertEquals(listOf("support_inquiry_clicked"), events.map { it.name }) }
        rule.onNodeWithText("문의 창구를 열지 못했어요. 다시 시도해 주세요.").assertDoesNotExist()

        rule.onNodeWithText("1:1 문의").assertIsEnabled().performClick()
        rule.runOnIdle {
            assertEquals(2, requests)
            assertEquals("success", events.last().properties["result"])
        }
    }

    @Test
    fun analyticsErrorDoesNotBlockUrlOpeningOrRetry() {
        var requests = 0
        show(
            linkOpener = ExternalLinkOpener { ++requests > 1 },
            onSupportEvent = { error("Analytics unavailable") },
        )

        rule.onNodeWithText("1:1 문의").performClick()
        rule.onNodeWithText("문의 창구를 열지 못했어요. 다시 시도해 주세요.").assertIsDisplayed()
        rule.onNodeWithText("1:1 문의").assertIsEnabled().performClick()
        rule.runOnIdle { assertEquals(2, requests) }
        rule.onNodeWithText("문의 창구를 열지 못했어요. 다시 시도해 주세요.").assertDoesNotExist()
    }

    @Test
    fun largeFontKeepsInquiryCopyAndAccountDeletionAccessible() {
        show(ExternalLinkOpener { true }, fontScale = 1.5f)

        rule.onNodeWithText("1:1 문의").performScrollTo().assertIsDisplayed().assertIsEnabled()
        rule.onNodeWithText("카카오톡으로 문의할 수 있어요").assertIsDisplayed()
        capture("support-large-font")
        rule.onNodeWithText("회원 탈퇴").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun realChannelLinkLeavesAppAndReturningDoesNotReopenIt() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("verifySupportLink") == "true")
        var requests = 0
        show(onRequest = { requests++ })

        rule.onNodeWithText("1:1 문의").performClick()
        rule.waitUntil(10_000) { rule.activity.lifecycle.currentState < Lifecycle.State.RESUMED }
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        automation.waitForIdle(500, 10_000)
        if (InstrumentationRegistry.getArguments().getString("captureSupport") == "true") {
            saveBitmap("support-channel-connection", requireNotNull(automation.takeScreenshot()))
        }
        rule.runOnUiThread {
            rule.activity.startActivity(
                Intent(rule.activity, ComponentActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_REORDER_TO_FRONT),
            )
        }
        rule.waitUntil(10_000) { rule.activity.lifecycle.currentState == Lifecycle.State.RESUMED }
        rule.waitForIdle()

        rule.onNodeWithText("마이페이지").assertIsDisplayed()
        rule.onNodeWithText("1:1 문의").assertIsEnabled()
        rule.runOnIdle { assertEquals(1, requests) }
        capture("support-returned")
    }

    private fun show(
        linkOpener: ExternalLinkOpener? = null,
        fontScale: Float = 1f,
        onRequest: () -> Unit = {},
        onSupportEvent: (AnalyticsEvent) -> Unit = {},
    ) {
        rule.setContent {
            val density = LocalDensity.current
            val opener = linkOpener ?: rememberExternalLinkOpener()
            CompositionLocalProvider(LocalDensity provides Density(density.density, fontScale)) {
                YeobaekTheme {
                    MyPageScreen(
                        uiState = MyPageUiState(id = 7, name = "조밀"),
                        appVersion = "1.8.0",
                        onDeleteAccountClick = {},
                        deleteAccount = {},
                        navigateToNickname = {},
                        navigateToGuide = {},
                        navigateToNotificationSettings = {},
                        onBackClick = {},
                        modifier = Modifier.testTag("support-screen"),
                        linkOpener = ExternalLinkOpener { url -> onRequest(); opener.open(url) },
                        onSupportEvent = onSupportEvent,
                    )
                }
            }
        }
    }

    private fun capture(name: String) {
        if (InstrumentationRegistry.getArguments().getString("captureSupport") != "true") return
        saveBitmap(name, rule.onNodeWithTag("support-screen").captureToImage().asAndroidBitmap())
    }

    private fun saveBitmap(name: String, bitmap: Bitmap) {
        if (InstrumentationRegistry.getArguments().getString("captureSupport") != "true") return
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "$name.png")
                put(MediaStore.MediaColumns.MIME_TYPE, "image/png")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/yeobaek-support-qa")
            }
            val resolver = rule.activity.contentResolver
            val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values))
            requireNotNull(resolver.openOutputStream(uri)).use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } else {
            val directory = File(requireNotNull(rule.activity.getExternalFilesDir(null)), "support-ui-qa").apply { mkdirs() }
            File(directory, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
    }
}
