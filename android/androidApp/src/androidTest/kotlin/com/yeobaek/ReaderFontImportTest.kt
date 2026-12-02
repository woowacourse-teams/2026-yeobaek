package com.yeobaek

import android.content.Context
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.russhwolf.settings.SharedPreferencesSettings
import com.yeobaek.core.readerfonts.AndroidReaderFontFiles
import com.yeobaek.core.readerfonts.PickedReaderFont
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontPickResult
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderSettings
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test

class ReaderFontImportTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val reader = ReaderViewerSettingsFixture(rule)
    private val testId = "reader-font-test-${UUID.randomUUID()}"
    private val context get() = rule.activity.applicationContext
    private val directory get() = File(context.cacheDir, testId)
    private val preferences get() = context.getSharedPreferences(testId, Context.MODE_PRIVATE)
    private fun library() = ReaderFontLibrary(AndroidReaderFontFiles(context, directory), SharedPreferencesSettings(preferences))
    private fun font(fileName: String = "ridibatang.otf") = PickedReaderFont(fileName, context.assets.open("composeResources/android.shared.generated.resources/font/$fileName").use { it.readBytes() })

    @After fun cleanUp() { directory.deleteRecursively(); preferences.edit().clear().commit() }

    @Test fun previewAddRestoreAndDuplicatePreserveReadingPosition() {
        val library = library()
        val file = font()
        reader.showReader(fontLibrary = library, fontPickerFactory = { onResult -> { onResult(ReaderFontPickResult.Picked(file)) } })
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        val originalFamily = reader.visibleText().layout.layoutInput.style.fontFamily
        openFonts()
        click("파일 추가")
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("추가하고 사용하기")).fetchSemanticsNodes().isNotEmpty() }
        assertEquals(originalFamily, reader.visibleText().layout.layoutInput.style.fontFamily)
        click("추가하고 사용하기")
        rule.waitUntil(10_000) { library.state.value.fonts.size == 1 }
        val added = library.state.value.fonts.single()
        rule.onNode(androidx.compose.ui.test.hasText(added.name) and androidx.compose.ui.test.isSelected()).performScrollTo().assertIsSelected()
        assertNotEquals(originalFamily, reader.visibleText().layout.layoutInput.style.fontFamily)
        reader.visibleText().assertAnchorAtTop(anchor)
        val restored = library()
        runBlocking {
            restored.initialize()
            assertEquals(listOf(added), restored.state.value.fonts)
            assertNotNull(restored.family(added.choice))
        }
        click("파일 추가")
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("사용하기")).fetchSemanticsNodes().isNotEmpty() }
        click("사용하기")
        rule.onNode(androidx.compose.ui.test.hasText(added.name) and androidx.compose.ui.test.isSelected()).performScrollTo().assertIsSelected()
        assertEquals(1, library.state.value.fonts.size)
        assertEquals(1, directory.listFiles()!!.size)
    }

    @Test fun cancelledAndInvalidFilesLeaveTheSelectedFontUnchanged() {
        val results = ArrayDeque(listOf(ReaderFontPickResult.Cancelled, ReaderFontPickResult.Picked(PickedReaderFont("broken.ttf", ByteArray(24)))))
        val library = library()
        reader.showReader(fontLibrary = library, fontPickerFactory = { onResult -> { onResult(results.removeFirst()) } })
        val family = reader.visibleText().layout.layoutInput.style.fontFamily
        openFonts()
        click("파일 추가")
        rule.onNodeWithText("마루부리").performScrollTo().assertIsSelected()
        click("파일 추가")
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("글꼴을 불러올 수 없어요")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("글꼴을 불러올 수 없어요").assertIsDisplayed()
        assertEquals(family, reader.visibleText().layout.layoutInput.style.fontFamily)
        assertTrue(library.state.value.fonts.isEmpty())
    }

    @Test fun unavailableSelectedFontFallsBackToMaruburi() {
        reader.showReader(initialSettings = ReaderSettings(font = ReaderFont.Added("0".repeat(64))), fontLibrary = library())
        openFonts()
        rule.onNodeWithText("마루부리").performScrollTo().assertIsSelected()
    }

    private fun openFonts() {
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
    }
    private fun click(text: String) { rule.onNodeWithText(text).performScrollTo().performClick() }
}
