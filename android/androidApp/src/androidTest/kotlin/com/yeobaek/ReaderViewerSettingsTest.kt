package com.yeobaek

import android.content.res.Configuration
import android.graphics.Bitmap
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.platform.app.InstrumentationRegistry
import com.yeobaek.core.designsystem.theme.YeobaekLightColorScheme
import com.yeobaek.core.readersettings.ReaderSetting
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.RuleChain

class ReaderViewerSettingsTest {
    val rule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val rules: RuleChain = RuleChain.outerRule(LandscapeDisplayRule()).around(rule)

    private val reader = ReaderViewerSettingsFixture(rule)
    private val sliders = mapOf(
        ReaderSetting.FONT_SIZE to "글자 크기",
        ReaderSetting.LINE_SPACING to "줄간격",
        ReaderSetting.PARAGRAPH_SPACING to "문단 간격",
        ReaderSetting.HORIZONTAL_MARGIN to "좌우 여백",
    )

    @Test
    fun bodyAndChapterTextFollowTheSelectedReaderTheme() {
        val chapterTitle = "테마 확인"
        reader.showReader(chapters = listOf(ChapterUiModel(1, 1, 1, 1, chapterTitle)))
        val themes = listOf(
            "다크 테마" to Color(0xFFEAEAEA),
            "화이트 테마" to YeobaekLightColorScheme.onBackground,
            "기본 테마" to YeobaekLightColorScheme.onBackground,
        )
        for ((label, expectedColor) in themes) {
            openSettings()
            rule.onNodeWithContentDescription(label).performScrollTo().performClick().assertIsSelected()
            closeSettings()
            captureScreen("text-$label")
            for (text in listOf(reader.body, chapterTitle)) {
                val layouts = mutableListOf<TextLayoutResult>()
                rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { action ->
                    assertTrue(action(layouts))
                }
                assertEquals("Text color after selecting $label", expectedColor, layouts.single().layoutInput.style.color)
            }
        }
    }

    @Test
    fun themesAndAllFourSteppedSlidersCanBeChangedThenReset() {
        val first = PassageUiModel(1, 1, 1, listOf(SentenceUiModel(1, 1, "앞 문단.", 0)))
        val second = PassageUiModel(2, 2, 1, listOf(SentenceUiModel(2, 1, "다음 문단.", 0)))
        reader.showReader(listOf(first, second), windowSize = null)
        openSettings()
        val themes = mapOf("화이트 테마" to "white", "기본 테마" to "default", "다크 테마" to "dark")
        rule.onNodeWithContentDescription("기본 테마").assertIsSelected()
        for ((selected, screenshotName) in themes) {
            rule.onNodeWithContentDescription(selected).performScrollTo().performClick()
            for (theme in themes.keys) {
                val choice = rule.onNodeWithContentDescription(theme)
                if (theme == selected) choice.assertIsSelected() else choice.assertIsNotSelected()
            }
            captureScreen(screenshotName)
        }
        for (setting in sliders.keys) {
            setSlider(setting, setting.options.last())
        }
        closeSettings()
        val firstBounds = rule.onNodeWithText(ReaderPassageText(first.sentences).text).getUnclippedBoundsInRoot()
        val secondBounds = rule.onNodeWithText(ReaderPassageText(second.sentences).text).getUnclippedBoundsInRoot()
        val viewport = rule.onNode(hasScrollAction()).getUnclippedBoundsInRoot()
        assertEquals(64f, (firstBounds.left - viewport.left).value, 1f)
        val topBarButton = rule.onNodeWithContentDescription("뷰어 설정 열기").getUnclippedBoundsInRoot()
        assertTrue(firstBounds.top >= topBarButton.bottom)
        assertEquals(64f, (secondBounds.top - firstBounds.bottom).value, 1f)
        openSettings()
        rule.onNodeWithText("초기화").performScrollTo().assertIsDisplayed().performClick()
        rule.onNodeWithContentDescription("기본 테마").assertIsSelected()
        for (setting in sliders.keys) {
            assertSlider(setting, setting.defaultValue)
        }
        closeSettings()
        rule.onNodeWithText("뷰어 설정").assertDoesNotExist()
        rule.onNodeWithText(ReaderPassageText(first.sentences).text).assertIsDisplayed()
    }

    @Test
    @LandscapeDisplay
    fun lastSliderIsReachableAndSettingsCanCloseInLandscape() {
        rule.waitUntil(10_000) {
            rule.activity.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
        }
        reader.showReader(windowSize = null)
        openSettings()
        captureScreen("landscape")
        setSlider(ReaderSetting.HORIZONTAL_MARGIN, 52)
        captureScreen("landscape-scrolled")
        closeSettings()
        rule.onNodeWithText("뷰어 설정").assertDoesNotExist()
        rule.onNodeWithText(reader.body).assertIsDisplayed()
    }

    private fun captureScreen(name: String) {
        rule.waitForIdle()
        val instrumentation = InstrumentationRegistry.getInstrumentation()
        try {
            val image = instrumentation.uiAutomation.takeScreenshot()
            if (image == null) {
                Log.w("ReaderViewerSettingsTest", "Screenshot capture returned no image: $name")
                return
            }
            try {
                val file = instrumentation.targetContext.cacheDir.resolve("reader-settings-$name.png")
                file.outputStream().use { stream ->
                    if (!image.compress(Bitmap.CompressFormat.PNG, 100, stream)) {
                        Log.w("ReaderViewerSettingsTest", "Screenshot PNG compression failed: $name")
                    }
                }
            } finally {
                image.recycle()
            }
        } catch (failure: Exception) {
            Log.w("ReaderViewerSettingsTest", "Screenshot capture or write failed: $name", failure)
        }
    }

    @Test
    fun changingTypographyAndMarginsKeepsTheReadCharacterAndDoesNotReportProgress() {
        reader.showReader()
        reader.dragReader()
        val before = reader.visibleText()
        val firstAnchor = before.firstVisibleCharacter(reader.body)
        assertTrue("The reader should be partway through the passage", firstAnchor > 0)
        val reportsBeforeChange = rule.runOnIdle { reader.reportedPassages }

        openSettings()
        setSlider(ReaderSetting.PARAGRAPH_SPACING, 64)
        rule.onNodeWithContentDescription("글자 크기").performScrollTo().performTouchInput {
            swipe(center.copy(x = width / 3f), center.copy(x = width - 1f), durationMillis = 300L)
        }
        assertSlider(ReaderSetting.FONT_SIZE, 26)
        setSlider(ReaderSetting.LINE_SPACING, 240)
        setSlider(ReaderSetting.HORIZONTAL_MARGIN, 60)
        closeSettings()

        val after = reader.visibleText()
        assertEquals(26f, after.layout.layoutInput.style.fontSize.value, 0.01f)
        assertEquals(62.4f, after.layout.layoutInput.style.lineHeight.value, 0.01f)
        assertTrue(
            "Wider margins must reduce the measured text width",
            after.layout.size.width < before.layout.size.width,
        )
        after.assertAnchorAtTop(firstAnchor)
        rule.runOnIdle { assertEquals(reportsBeforeChange, reader.reportedPassages) }

        reader.dragReader()
        val secondAnchor = reader.visibleText().firstVisibleCharacter(reader.body)
        assertTrue("Reader drag must establish a later anchor", secondAnchor > firstAnchor)
        val reportsAfterDrag = rule.runOnIdle { reader.reportedPassages }
        assertTrue("An actual reader drag must resume reporting", reportsAfterDrag > reportsBeforeChange)
        openSettings()
        setSlider(ReaderSetting.PARAGRAPH_SPACING, 0)
        closeSettings()
        reader.visibleText().assertAnchorAtTop(secondAnchor)
        rule.runOnIdle { assertEquals(reportsAfterDrag, reader.reportedPassages) }
    }

    @Test
    fun eachSettingsSessionKeepsItsOwnAnchorAfterAccessibilityScrolling() {
        reader.showReader()
        reader.dragReader()
        val firstAnchor = reader.visibleText().firstVisibleCharacter(reader.body)
        assertTrue(firstAnchor > 0)
        openSettings()
        val slider = rule.onNodeWithContentDescription("좌우 여백").performScrollTo().fetchSemanticsNode()
        val change = requireNotNull(slider.config[SemanticsActions.SetProgress].action)
        val close = requireNotNull(
            rule.onNodeWithContentDescription("뷰어 설정 닫기").fetchSemanticsNode()
                .config[SemanticsActions.OnClick].action,
        )
        rule.runOnIdle {
            assertTrue(change(48f))
            assertTrue(close())
        }
        reader.visibleText().assertAnchorAtTop(firstAnchor)

        reader.scrollReaderWithAccessibility()
        val secondAnchor = reader.visibleText().firstVisibleCharacter(reader.body)
        assertTrue("Accessibility scroll must reach a later position", secondAnchor > firstAnchor)
        openSettings()
        setSlider(ReaderSetting.LINE_SPACING, 160)
        setSlider(ReaderSetting.HORIZONTAL_MARGIN, 20)
        setSlider(ReaderSetting.PARAGRAPH_SPACING, 0)
        closeSettings()
        reader.visibleText().assertAnchorAtTop(secondAnchor)
    }

    @Test
    fun overlappingSliderChangesPreservePositionAndResumeProgressReporting() {
        reader.showReader()
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        openSettings()
        val font = requireNotNull(
            rule.onNodeWithContentDescription("글자 크기").performScrollTo().fetchSemanticsNode()
                .config[SemanticsActions.SetProgress].action,
        )
        val spacing = requireNotNull(
            rule.onNodeWithContentDescription("줄간격").performScrollTo().fetchSemanticsNode()
                .config[SemanticsActions.SetProgress].action,
        )
        rule.runOnIdle {
            assertTrue(font(26f))
            assertTrue(spacing(240f))
        }
        closeSettings()
        val after = reader.visibleText()
        assertEquals(26f, after.layout.layoutInput.style.fontSize.value, 0.01f)
        assertEquals(62.4f, after.layout.layoutInput.style.lineHeight.value, 0.01f)
        after.assertAnchorAtTop(anchor)
        val positionBeforeScroll = after.firstVisibleCharacter(reader.body)
        val reportsBeforeScroll = rule.runOnIdle { reader.reportedPassages }
        reader.scrollReaderWithAccessibility()
        assertTrue(reader.visibleText().firstVisibleCharacter(reader.body) > positionBeforeScroll)
        rule.runOnIdle { assertTrue(reader.reportedPassages > reportsBeforeScroll) }
    }

    private fun openSettings() {
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithText("뷰어 설정").assertIsDisplayed()
    }

    private fun closeSettings() {
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().assertIsDisplayed().performClick()
    }

    private fun setSlider(setting: ReaderSetting, value: Int) {
        val slider = rule.onNodeWithContentDescription(sliders.getValue(setting))
        slider.performScrollTo().assertIsDisplayed()
        slider.performSemanticsAction(SemanticsActions.SetProgress) { change -> assertTrue(change(value.toFloat())) }
        assertSlider(setting, value)
    }

    private fun assertSlider(setting: ReaderSetting, value: Int) {
        val range = setting.options.first().toFloat()..setting.options.last().toFloat()
        rule.onNodeWithContentDescription(sliders.getValue(setting)).performScrollTo().assert(
            SemanticsMatcher.expectValue(
                SemanticsProperties.ProgressBarRangeInfo,
                ProgressBarRangeInfo(value.toFloat(), range, setting.options.size - 2),
            ),
        )
    }
}
