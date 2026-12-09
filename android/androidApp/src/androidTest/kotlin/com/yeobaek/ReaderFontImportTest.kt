package com.yeobaek

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.content.Context
import android.content.ContentValues
import android.os.Build
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.russhwolf.settings.SharedPreferencesSettings
import com.yeobaek.core.analytics.ReaderDetailAction
import com.yeobaek.core.analytics.ReaderDetailEvent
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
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
    private fun font(fileName: String = "iropkebatang-regular.otf") = PickedReaderFont(fileName, context.assets.open("composeResources/android.shared.generated.resources/font/$fileName").use { it.readBytes() })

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
        rule.onNodeWithText("고운돋움").performScrollTo().assertIsSelected()
        click("파일 추가")
        rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("글꼴을 불러올 수 없어요")).fetchSemanticsNodes().isNotEmpty() }
        rule.onNodeWithText("글꼴을 불러올 수 없어요").assertIsDisplayed()
        assertEquals(family, reader.visibleText().layout.layoutInput.style.fontFamily)
        assertTrue(library.state.value.fonts.isEmpty())
    }

    @Test fun unavailableSelectedFontFallsBackToGowunDodum() {
        reader.showReader(initialSettings = ReaderSettings(font = ReaderFont.Added("0".repeat(64))), fontLibrary = library())
        openFonts()
        rule.onNodeWithText("고운돋움").performScrollTo().assertIsSelected()
    }

    @Test fun nativeFilePickerImportsAFontAndCancellationKeepsTheCurrentFont() {
        org.junit.Assume.assumeTrue(Build.VERSION.SDK_INT >= 29)
        val resolver = context.contentResolver
        val file = font()
        val name = "$testId.otf"
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, name)
            put(MediaStore.MediaColumns.MIME_TYPE, "application/octet-stream")
            put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/")
        }))
        val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
        val originalFlags = automation.serviceInfo.flags
        try {
            automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS }
            resolver.openOutputStream(uri)!!.use { it.write(file.bytes) }
            val library = library()
            val events = mutableListOf<ReaderDetailEvent>()
            reader.showReader(fontLibrary = library, onReaderEvent = events::add)
            openFonts()
            click("파일 추가")
            rule.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.contains("documentsui") == true }
            automation.executeShellCommand("input keyevent KEYCODE_BACK").close()
            rule.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.toString() == context.packageName }
            rule.onNodeWithText("고운돋움").performScrollTo().assertIsSelected()
            click("파일 추가")
            openDownloads(automation)
            rule.waitUntil(10_000) { findFileNode(automation.rootInActiveWindow, name) != null }
            clickPickerNode(requireNotNull(findFileNode(automation.rootInActiveWindow, name)))
            rule.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.toString() == context.packageName }
            rule.waitUntil(10_000) { rule.onAllNodes(androidx.compose.ui.test.hasText("추가하고 사용하기")).fetchSemanticsNodes().isNotEmpty() }
            rule.onNodeWithText(name).assertIsDisplayed()
            click("추가하고 사용하기")
            rule.waitUntil(10_000) { library.state.value.fonts.size == 1 }
            rule.waitUntil(10_000) { events.any { it.action == ReaderDetailAction.FONT_IMPORT_RESULT } }
            val opened = events.filter { it.action == ReaderDetailAction.FILE_PICKER_OPENED }
            val closed = events.filter { it.action == ReaderDetailAction.FILE_PICKER_CLOSED }
            assertEquals(listOf("cancelled", "selected"), closed.map { it.properties["result"] })
            assertEquals(opened.map { it.properties["operation_id"] }, closed.map { it.properties["operation_id"] })
            assertEquals(1, events.mapNotNull { it.properties["settings_session_id"] }.distinct().size)
            assertEquals(1, events.count { it.action == ReaderDetailAction.SETTINGS_PAGE_VIEWED && it.properties["page"] == "font_list" })
            assertTrue(events.none { it.properties.toString().contains(name) })
        } finally {
            automation.serviceInfo = automation.serviceInfo.apply { flags = originalFlags }
            resolver.delete(uri, null, null)
        }
    }

    private fun openDownloads(automation: UiAutomation) {
        rule.waitUntil(10_000) { automation.rootInActiveWindow?.packageName?.contains("documentsui") == true }
        val pickerPackage = requireNotNull(automation.rootInActiveWindow?.packageName).toString()
        val rootsId = "$pickerPackage:id/roots_list"
        val showRoots = pickerString(pickerPackage, "drawer_open")
        val downloads = pickerString("com.android.providers.downloads", "root_downloads")
        if (automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId(rootsId).isNullOrEmpty()) {
            rule.waitUntil(10_000) { findPickerNode(automation.rootInActiveWindow) { it.contentDescription?.toString() == showRoots } != null }
            clickPickerNode(requireNotNull(findPickerNode(automation.rootInActiveWindow) { it.contentDescription?.toString() == showRoots }))
        }
        rule.waitUntil(10_000) {
            automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId(rootsId)?.any { findFileNode(it, downloads) != null } == true
        }
        val roots = automation.rootInActiveWindow.findAccessibilityNodeInfosByViewId(rootsId).first()
        clickPickerNode(requireNotNull(findFileNode(roots, downloads)))
        rule.waitUntil(10_000) { automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId(rootsId).isNullOrEmpty() }
    }

    private fun pickerString(packageName: String, name: String): String {
        val descriptor = InstrumentationRegistry.getInstrumentation().uiAutomation.executeShellCommand("cmd overlay lookup $packageName $packageName:string/$name")
        return ParcelFileDescriptor.AutoCloseInputStream(descriptor).bufferedReader().use { it.readText().trim() }.also { assertTrue("Missing picker string: $packageName/$name", it.isNotEmpty()) }
    }

    private fun clickPickerNode(node: AccessibilityNodeInfo) {
        var target = node
        while (!target.isClickable && target.parent != null) target = target.parent
        assertTrue(target.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

    private fun findFileNode(node: AccessibilityNodeInfo?, name: String): AccessibilityNodeInfo? = findPickerNode(node) { it.text?.toString() == name }

    private fun findPickerNode(node: AccessibilityNodeInfo?, matches: (AccessibilityNodeInfo) -> Boolean): AccessibilityNodeInfo? {
        if (node == null) return null
        if (matches(node)) return node
        for (index in 0 until node.childCount) findPickerNode(node.getChild(index), matches)?.let { return it }
        return null
    }

    @Test fun deletingUnusedAndSelectedFontsHonorsCancellationAndPreservesReadingPosition() {
        val library = library()
        val (selected, other) = runBlocking {
            library.add(library.prepare(font())) to library.add(library.prepare(font("gowundodum-regular.ttf")))
        }
        reader.showReader(initialSettings = ReaderSettings(font = selected.choice), fontLibrary = library)
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        val family = reader.visibleText().layout.layoutInput.style.fontFamily
        openFonts()
        click("관리")
        rule.onNodeWithContentDescription("${selected.name} 삭제").performScrollTo().performClick()
        rule.onNodeWithText("고운돋움으로 변경됩니다.").assertIsDisplayed()
        click("취소")
        assertEquals(2, library.state.value.fonts.size)
        assertEquals(family, reader.visibleText().layout.layoutInput.style.fontFamily)
        rule.onNodeWithContentDescription("${other.name} 삭제").performScrollTo().performClick()
        rule.onNodeWithText("고운돋움으로 변경됩니다.").assertDoesNotExist()
        click("삭제하기")
        rule.waitUntil(10_000) { library.state.value.fonts.size == 1 }
        assertEquals(family, reader.visibleText().layout.layoutInput.style.fontFamily)
        rule.onNodeWithContentDescription("${selected.name} 삭제").performScrollTo().performClick()
        click("삭제하기")
        rule.waitUntil(10_000) { library.state.value.fonts.isEmpty() }
        rule.onNodeWithText("고운돋움").performScrollTo().assertIsSelected()
        assertNotEquals(family, reader.visibleText().layout.layoutInput.style.fontFamily)
        reader.visibleText().assertAnchorAtTop(anchor)
        assertTrue(directory.listFiles()!!.isEmpty())
    }

    private fun openFonts() {
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
    }
    private fun click(text: String) { rule.onNodeWithText(text).performScrollTo().performClick() }
}
