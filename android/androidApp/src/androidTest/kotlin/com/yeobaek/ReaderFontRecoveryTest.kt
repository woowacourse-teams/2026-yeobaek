package com.yeobaek

import android.content.Context
import android.system.Os
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import com.russhwolf.settings.SharedPreferencesSettings
import com.yeobaek.core.readerfonts.AndroidReaderFontFiles
import com.yeobaek.core.readerfonts.AddedReaderFontInfo
import com.yeobaek.core.readerfonts.MAX_READER_FONT_BYTES
import com.yeobaek.core.readerfonts.PickedReaderFont
import com.yeobaek.core.readerfonts.ReaderFontException
import com.yeobaek.core.readerfonts.ReaderFontFiles
import com.yeobaek.core.readerfonts.ReaderFontLibrary
import com.yeobaek.core.readerfonts.ReaderFontProblem
import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.ReaderFontSelectionOrigin
import com.yeobaek.data.local.ReaderPreferences
import java.io.File
import java.io.RandomAccessFile
import java.util.UUID
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Rule
import org.junit.Test

class ReaderFontRecoveryTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()
    private val reader = ReaderViewerSettingsFixture(rule)
    private val testId = "reader-font-recovery-${UUID.randomUUID()}"
    private val context get() = rule.activity.applicationContext
    private val directory get() = File(context.cacheDir, testId)
    private val stored get() = context.getSharedPreferences(testId, Context.MODE_PRIVATE)
    private val settings get() = SharedPreferencesSettings(stored)
    private val preferences get() = ReaderPreferences(settings)
    private fun disk() = AndroidReaderFontFiles(context, directory)

    @After fun cleanUp() { directory.deleteRecursively(); stored.edit().clear().commit() }

    @Test fun transientReadFailureKeepsTheSavedChoiceAndRecoversWithoutMovingTheReadAnchor() {
        val disk = disk()
        val font = seedFont(disk)
        preferences.saveFont(font.choice)
        val failRead = AtomicBoolean(true)
        val reads = AtomicInteger()
        val files = object : ReaderFontFiles by disk {
            override suspend fun read(id: String): ByteArray? {
                reads.incrementAndGet()
                if (failRead.get()) throw ReaderFontException(ReaderFontProblem.READ_FAILED)
                return disk.read(id)
            }
        }
        val library = ReaderFontLibrary(files, settings)
        reader.showReader(initialSettings = preferences.getSettings(), fontLibrary = library,
            onFontFallback = { preferences.saveFont(ReaderFont.Default, ReaderFontSelectionOrigin.FALLBACK) })
        assertEquals(font.choice, preferences.getSettings().font)
        rule.onNodeWithText("글꼴을 불러오지 못해 기본 글꼴로 표시하고 있어요.").assertIsDisplayed()
        val temporaryFamily = reader.visibleText().layout.layoutInput.style.fontFamily
        rule.onNodeWithText("다시 시도").performClick()
        rule.waitUntil(10_000) { reads.get() >= 2 }
        rule.waitForIdle()
        assertEquals(font.choice, preferences.getSettings().font)
        rule.onNodeWithText("다시 시도").assertIsEnabled()
        reader.dragReader()
        val anchor = reader.visibleText().firstVisibleCharacter(reader.body)
        failRead.set(false)
        rule.onNodeWithText("다시 시도").performClick()
        rule.waitUntil(10_000) { library.state.value.families.containsKey(font.id) }
        waitForRecovery()
        rule.onNodeWithText("글꼴을 불러오지 못해 기본 글꼴로 표시하고 있어요.").assertDoesNotExist()
        assertNotEquals(temporaryFamily, reader.visibleText().layout.layoutInput.style.fontFamily)
        reader.visibleText().assertAnchorAtTop(anchor)
        assertEquals(font.choice, preferences.getSettings().font)
        assertEquals(ReaderFontSelectionOrigin.USER, preferences.getFontSelectionOrigin())
        reader.dragReader()
        val nextAnchor = reader.visibleText().firstVisibleCharacter(reader.body)
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
        rule.onNodeWithText(font.name).performScrollTo().assertIsSelected()
        rule.onNodeWithText("리디바탕").performScrollTo().performClick()
        reader.visibleText().assertAnchorAtTop(nextAnchor)
    }
    @Test fun selectingTheSameFontAfterAReadFailureCanRetryIt() {
        val disk = disk()
        val font = seedFont(disk)
        preferences.saveFont(font.choice)
        val failRead = AtomicBoolean(true)
        val files = object : ReaderFontFiles by disk {
            override suspend fun read(id: String): ByteArray? {
                if (failRead.get()) throw ReaderFontException(ReaderFontProblem.READ_FAILED)
                return disk.read(id)
            }
        }
        reader.showReader(initialSettings = preferences.getSettings(), fontLibrary = ReaderFontLibrary(files, settings),
            onFontFallback = { preferences.saveFont(ReaderFont.Default, ReaderFontSelectionOrigin.FALLBACK) })
        val temporaryFamily = reader.visibleText().layout.layoutInput.style.fontFamily
        failRead.set(false)
        rule.onNodeWithContentDescription("뷰어 설정 열기").performClick()
        rule.onNodeWithContentDescription("글꼴 선택 열기").performScrollTo().performClick()
        rule.onNodeWithText(font.name).performScrollTo().performClick()
        rule.onNodeWithContentDescription("뷰어 설정 닫기").performScrollTo().performClick()
        waitForRecovery()
        rule.onNodeWithText("글꼴을 불러오지 못해 기본 글꼴로 표시하고 있어요.").assertDoesNotExist()
        assertNotEquals(temporaryFamily, reader.visibleText().layout.layoutInput.style.fontFamily)
        assertEquals(font.choice, preferences.getSettings().font)
    }

    @Test fun aConfirmedMissingFontStillFallsBackPermanently() {
        showPermanentlyUnavailableFont(missing = true)
    }

    @Test fun aConfirmedInvalidFontStillFallsBackPermanently() {
        showPermanentlyUnavailableFont(missing = false)
    }

    @Test fun nativeAndroidFilesDistinguishMissingInvalidAndIoFailures() {
        val disk = disk()
        val id = "a".repeat(64)
        assertFalse(runBlocking { disk.exists(id) })
        assertNull(runBlocking { disk.read(id) })
        directory.mkdirs()
        val file = File(directory, "$id.font")
        Os.symlink(file.path, file.path)
        assertEquals(ReaderFontProblem.READ_FAILED, assertThrows(ReaderFontException::class.java) { runBlocking { disk.exists(id) } }.problem)
        assertEquals(ReaderFontProblem.READ_FAILED, assertThrows(ReaderFontException::class.java) { runBlocking { disk.read(id) } }.problem)
        check(file.delete())
        file.writeBytes(byteArrayOf())
        assertEquals(ReaderFontProblem.INVALID_FILE, assertThrows(ReaderFontException::class.java) { runBlocking { disk.read(id) } }.problem)
        RandomAccessFile(file, "rw").use { it.setLength(MAX_READER_FONT_BYTES.toLong() + 1) }
        assertEquals(ReaderFontProblem.TOO_LARGE, assertThrows(ReaderFontException::class.java) { runBlocking { disk.read(id) } }.problem)
    }

    private fun waitForRecovery() {
        rule.waitUntil(10_000) {
            rule.onAllNodes(androidx.compose.ui.test.hasText("글꼴을 불러오지 못해 기본 글꼴로 표시하고 있어요.")).fetchSemanticsNodes().isEmpty()
        }
        rule.waitForIdle()
    }

    private fun seedFont(disk: ReaderFontFiles): AddedReaderFontInfo = runBlocking {
        val library = ReaderFontLibrary(disk, settings)
        val bytes = context.assets.open("composeResources/android.shared.generated.resources/font/iropkebatang-regular.otf").use { it.readBytes() }
        library.add(library.prepare(PickedReaderFont("personal.otf", bytes)))
    }

    private fun showPermanentlyUnavailableFont(missing: Boolean) {
        val disk = disk()
        val font = seedFont(disk)
        preferences.saveFont(font.choice)
        runBlocking {
            if (missing) disk.delete(font.id) else disk.write(font.id, byteArrayOf(1))
        }
        reader.showReader(initialSettings = preferences.getSettings(), fontLibrary = ReaderFontLibrary(disk, settings),
            onFontFallback = { preferences.saveFont(ReaderFont.Default, ReaderFontSelectionOrigin.FALLBACK) })
        assertEquals(ReaderFont.Default, preferences.getSettings().font)
        assertEquals(ReaderFontSelectionOrigin.FALLBACK, preferences.getFontSelectionOrigin())
        rule.onNodeWithText("글꼴을 불러오지 못해 기본 글꼴로 표시하고 있어요.").assertDoesNotExist()
    }

}
