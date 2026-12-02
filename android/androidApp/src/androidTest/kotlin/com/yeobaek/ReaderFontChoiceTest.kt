package com.yeobaek

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import com.yeobaek.feature.reader.ReaderPassageText
import com.yeobaek.feature.reader.model.ChapterUiModel
import com.yeobaek.feature.reader.model.PassageUiModel
import com.yeobaek.feature.reader.model.SentenceUiModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ReaderFontChoiceTest {
    @get:Rule
    val rule = createAndroidComposeRule<ComponentActivity>()
    private val reader = ReaderViewerSettingsFixture(rule)

    @Test
    fun fontSelectionKeepsTheReadCharacterAndResetRestoresGowunDodum() {
        reader.showReader()
        val defaultFamily = reader.visibleText().layout.layoutInput.style.fontFamily
        val toolbarFamily = textLayout("뷰어 테스트 책").layoutInput.style.fontFamily
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        assertTrue(anchor > 0)
        val reports = rule.runOnIdle { reader.reportedPassages }
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
        for (name in listOf("리디바탕", "이롭게 바탕체", "고운바탕체", "시스템 기본")) {
            rule.onNodeWithText(name).performScrollTo().performClick().assertIsSelected()
            val text = reader.visibleText()
            text.assertAnchorAtTop(anchor)
            assertNotEquals(defaultFamily, text.layout.layoutInput.style.fontFamily)
            assertEquals(text.layout.layoutInput.style.fontFamily, textLayout("뷰어 테스트 책").layoutInput.style.fontFamily)
        }
        rule.onNodeWithContentDescription("이전 설정으로").performScrollTo().performClick()
        rule.onNodeWithText("초기화").performScrollTo().performClick()
        rule.onNodeWithText("고운돋움").assertIsDisplayed()
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
        assertEquals(defaultFamily, reader.visibleText().layout.layoutInput.style.fontFamily)
        assertEquals(toolbarFamily, textLayout("뷰어 테스트 책").layoutInput.style.fontFamily)
        reader.visibleText().assertAnchorAtTop(anchor)
        rule.runOnIdle { assertEquals(reports, reader.reportedPassages) }
    }

    @Test
    fun bookTitleChaptersAndContentsUseTheSelectedFontWhileMenuHeadingsKeepTheirFont() {
        val passage = PassageUiModel(1, 1, 1, listOf(SentenceUiModel(1, 1, "첫 문단을 읽습니다.", 0)))
        val body = ReaderPassageText(passage.sentences).text
        reader.showReader(passages = listOf(passage), chapters = listOf(ChapterUiModel(1, 1, 1, 1, "첫 장")))
        val oldFamily = textLayout(body).layoutInput.style.fontFamily
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        val menuFamily = textLayout("뷰어 설정").layoutInput.style.fontFamily
        rule.onNodeWithContentDescription("다크 테마").performScrollTo().performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
        rule.onNodeWithText("고운바탕체").performScrollTo().performClick().assertIsSelected()
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
        assertNotEquals(oldFamily, textLayout(body).layoutInput.style.fontFamily)
        assertEquals(textLayout(body).layoutInput.style.fontFamily, textLayout("첫 장").layoutInput.style.fontFamily)
        val selectedFamily = textLayout(body).layoutInput.style.fontFamily
        assertEquals(selectedFamily, textLayout("뷰어 테스트 책").layoutInput.style.fontFamily)
        rule.onNodeWithContentDescription("목차 열기").performClick()
        val results = mutableListOf<TextLayoutResult>()
        rule.onNode(hasText("첫 장") and hasClickAction())
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get -> assertTrue(get(results)) }
        assertEquals(selectedFamily, results.single().layoutInput.style.fontFamily)
        assertEquals(menuFamily, textLayout("목차").layoutInput.style.fontFamily)
    }

    private fun textLayout(text: String): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        rule.onNodeWithText(text).performSemanticsAction(SemanticsActions.GetTextLayoutResult) { get -> assertTrue(get(results)) }
        return results.single()
    }
}
