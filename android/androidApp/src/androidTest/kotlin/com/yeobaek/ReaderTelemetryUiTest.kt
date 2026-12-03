package com.yeobaek

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.russhwolf.settings.SharedPreferencesSettings
import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.analytics.ReaderDetailEvent
import com.yeobaek.core.readerfonts.AndroidReaderFontFiles
import com.yeobaek.core.readerfonts.PickedReaderFont
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontPickResult
import java.io.File
import java.util.UUID
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderTelemetryUiTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val reader = ReaderViewerSettingsFixture(rule)
    private val events = mutableListOf<ReaderDetailEvent>()
    private val testId = "reader-telemetry-${UUID.randomUUID()}"
    private val context get() = rule.activity.applicationContext
    private val directory get() = File(context.cacheDir, testId)
    private val preferences get() = context.getSharedPreferences(testId, Context.MODE_PRIVATE)
    private fun library() = ReaderFontLibrary(AndroidReaderFontFiles(context, directory), SharedPreferencesSettings(preferences))
    private fun captured(action: ReaderDetailAction) = events.filter { it.action == action }.map { it.properties }
    private fun click(text: String) = rule.onNodeWithText(text).performScrollTo().performClick()
    private fun openFonts() {
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
    }
    private fun await(action: ReaderDetailAction, count: Int = 1) {
        rule.waitUntil(10_000) { captured(action).size == count }
    }
    @After fun cleanUp() { directory.deleteRecursively(); preferences.edit().clear().commit() }

    @Test fun bodyBarsFontClicksAndAppliedLayoutHaveDistinctEvents() {
        reader.showReader(onReaderEvent = events::add)
        await(ReaderDetailAction.CONTENTS_SHOWN)
        val list = rule.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
        repeat(2) {
            val toggle = list.fetchSemanticsNode().config[SemanticsActions.CustomActions].single().action
            rule.runOnIdle { assertTrue(toggle()) }
        }
        reader.dragReader()
        openFonts()
        click("고운돋움")
        click("리디바탕")
        await(ReaderDetailAction.SETTINGS_APPLY_RESULT)
        val clicks = captured(ReaderDetailAction.FONT_OPTION_CLICKED)
        assertEquals(listOf(true, false), clicks.map { it["is_same_selection"] })
        assertEquals(1, captured(ReaderDetailAction.CONTENTS_SHOWN).size)
        assertEquals(listOf("settings", "font_list"), captured(ReaderDetailAction.SETTINGS_PAGE_VIEWED).map { it["page"] })
        assertEquals(listOf(false, true), captured(ReaderDetailAction.BARS_TOGGLED).map { it["to_visible"] })
        assertEquals("accessibility", captured(ReaderDetailAction.BARS_TOGGLED).first()["trigger"])
        assertEquals("applied", captured(ReaderDetailAction.SETTINGS_APPLY_RESULT).single()["result"])
        assertEquals("preserved", captured(ReaderDetailAction.SETTINGS_APPLY_RESULT).single()["position_restore_result"])
    }

    @Test fun cancelledPickerAndInvalidFontKeepTheSameSettingsFlow() {
        val results = ArrayDeque(listOf(ReaderFontPickResult.Cancelled, ReaderFontPickResult.Picked(PickedReaderFont("private-name.ttf", ByteArray(24)))))
        reader.showReader(fontLibrary = library(), onReaderEvent = events::add,
            fontPickerFactory = { onResult -> { onResult(results.removeFirst()) } })
        openFonts()
        click("파일 추가")
        click("파일 추가")
        await(ReaderDetailAction.FONT_VALIDATION_RESULT)
        await(ReaderDetailAction.SETTINGS_PAGE_VIEWED, 3)
        assertEquals(listOf("cancelled", "selected"), captured(ReaderDetailAction.FILE_PICKER_CLOSED).map { it["result"] })
        assertEquals("failed", captured(ReaderDetailAction.FONT_VALIDATION_RESULT).single()["result"])
        val flowIds = events.mapNotNull { it.properties["settings_session_id"] }.distinct()
        assertEquals(1, flowIds.size)
        assertEquals(2, captured(ReaderDetailAction.FILE_PICKER_OPENED).map { it["operation_id"] }.distinct().size)
        assertEquals(1, captured(ReaderDetailAction.SETTINGS_PAGE_VIEWED).count { it["page"] == "font_list" })
        assertTrue(captured(ReaderDetailAction.FONT_IMPORT_RESULT).isEmpty())
        assertFalse(events.toString().contains("private-name"))
    }

    @Test fun nativeFontImportDuplicateAndCurrentFontDeletionAreTrackedAtCompletion() {
        val library = library()
        val bytes = context.assets.open("composeResources/android.shared.generated.resources/font/iropkebatang-regular.otf").use { it.readBytes() }
        reader.showReader(fontLibrary = library, onReaderEvent = events::add,
            fontPickerFactory = { onResult -> { onResult(ReaderFontPickResult.Picked(PickedReaderFont("personal.otf", bytes))) } })
        openFonts()
        click("파일 추가")
        rule.waitUntil(10_000) { captured(ReaderDetailAction.SETTINGS_PAGE_VIEWED).any { it["page"] == "font_preview" } }
        click("추가하고 사용하기")
        await(ReaderDetailAction.FONT_IMPORT_RESULT)
        click("파일 추가")
        rule.waitUntil(10_000) { captured(ReaderDetailAction.FONT_VALIDATION_RESULT).size == 2 }
        click("사용하기")
        await(ReaderDetailAction.FONT_IMPORT_RESULT, 2)
        click("관리")
        val name = library.state.value.fonts.single().name
        rule.onNodeWithContentDescription("$name 삭제").performScrollTo().performClick()
        click("취소")
        rule.onNodeWithContentDescription("$name 삭제").performScrollTo().performClick()
        click("삭제하기")
        await(ReaderDetailAction.FONT_DELETE_RESULT)
        assertEquals(listOf(false, true), captured(ReaderDetailAction.FONT_VALIDATION_RESULT).map { it["is_duplicate"] })
        assertEquals(listOf(true, false), captured(ReaderDetailAction.FONT_IMPORT_RESULT).map { it["created_new_entry"] })
        assertEquals(1, captured(ReaderDetailAction.FONT_DELETE_CANCELLED).size)
        val deleted = captured(ReaderDetailAction.FONT_DELETE_RESULT).single()
        assertEquals(captured(ReaderDetailAction.FONT_DELETE_REQUESTED).last()["operation_id"], deleted["delete_request_id"])
        assertEquals(true, deleted["is_current_font"])
        assertEquals(true, deleted["fallback_applied"])
        assertEquals(0, deleted["remaining_font_count"])
        assertFalse(events.toString().contains("personal.otf"))
    }

    @Test fun chapterExposureCountsOnceAndOnlyAfterItHasBeenVisible() {
        reader.showReader(chapters = listOf(ChapterUiModel(1, 1, 1, 1, "첫 장")), onReaderEvent = events::add)
        await(ReaderDetailAction.CHAPTER_TITLE_SHOWN)
        openFonts()
        click("리디바탕")
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
        rule.waitForIdle()
        assertEquals(1, captured(ReaderDetailAction.CHAPTER_TITLE_SHOWN).size)
        assertEquals(1L, captured(ReaderDetailAction.CHAPTER_TITLE_SHOWN).single()["chapter_id"])
    }

    @Test fun chapterExposureDoesNotCountAClippedQuarterOfTheTitleAsFullyVisible() {
        rule.mainClock.autoAdvance = false
        try {
            val title = "첫 장"
            reader.showReader(chapters = listOf(ChapterUiModel(1, 1, 1, 1, title)), onReaderEvent = events::add)
            val list = rule.onNode(hasScrollAction() and SemanticsMatcher.keyIsDefined(SemanticsActions.CustomActions))
            val toggleBars = list.fetchSemanticsNode().config[SemanticsActions.CustomActions].single().action
            rule.runOnIdle { assertTrue(toggleBars()) }
            rule.mainClock.advanceTimeByFrame()
            val heading = rule.onNodeWithText(title).fetchSemanticsNode()
            val viewport = list.fetchSemanticsNode().boundsInRoot
            val distance = heading.positionInRoot.y + heading.size.height * 0.75f - viewport.top
            list.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, distance)) }
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            val clipped = rule.onNodeWithText(title).fetchSemanticsNode()
            assertTrue("Some of the title must remain visible", clipped.boundsInRoot.height > 0f)
            assertTrue("Less than half of the full title must be visible", clipped.boundsInRoot.height < clipped.size.height / 2f)
            rule.runOnIdle { assertTrue("A clipped title must not produce an exposure event", captured(ReaderDetailAction.CHAPTER_TITLE_SHOWN).isEmpty()) }

            list.performSemanticsAction(SemanticsActions.ScrollBy) { assertTrue(it(0f, -distance)) }
            rule.mainClock.advanceTimeBy(1_000)
            rule.waitForIdle()
            rule.runOnIdle { assertEquals(1, captured(ReaderDetailAction.CHAPTER_TITLE_SHOWN).size) }
        } finally {
            rule.mainClock.autoAdvance = true
        }
    }

    @Test fun sliderDragProducesOneOperationWithSeveralPreviewChanges() {
        reader.showReader(onReaderEvent = events::add)
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("줄간격").performScrollTo().performTouchInput {
            swipe(center.copy(x = width * 0.2f), center.copy(x = width * 0.9f), durationMillis = 600)
        }
        await(ReaderDetailAction.ADJUSTMENT_FINISHED)
        assertEquals(1, captured(ReaderDetailAction.ADJUSTMENT_STARTED).size)
        assertTrue((captured(ReaderDetailAction.ADJUSTMENT_FINISHED).single()["preview_change_count"] as Int) > 1)
    }

    @Test fun sliderAccessibilityChangeProducesOneGestureAndOneAppliedResult() {
        reader.showReader(onReaderEvent = events::add)
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글자 크기").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { assertTrue(it(22f)) }
        await(ReaderDetailAction.SETTINGS_APPLY_RESULT)
        assertEquals(1, captured(ReaderDetailAction.ADJUSTMENT_STARTED).size)
        assertEquals(1, captured(ReaderDetailAction.ADJUSTMENT_FINISHED).size)
        assertEquals(18, captured(ReaderDetailAction.ADJUSTMENT_FINISHED).single()["from_value"])
        assertEquals(22, captured(ReaderDetailAction.ADJUSTMENT_FINISHED).single()["to_value"])
    }
}
