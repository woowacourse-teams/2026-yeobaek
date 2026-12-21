package com.yeobaek.core.readerfonts

import androidx.compose.ui.text.font.FontFamily
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest

class ReaderFontLibraryTest {
    @Test
    fun deletingRemovesOnlyTheChosenFileAndSurvivesRecreation() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val first = library.add(library.prepare(PickedReaderFont("first.ttf", validFontBytes())))
        val second = library.add(library.prepare(PickedReaderFont("second.ttf", validFontBytes("다른 글꼴"))))
        library.remove(first.choice)
        assertEquals(listOf(second), library.state.value.fonts)
        assertEquals(setOf(second.id), files.saved.keys)
        assertEquals(setOf(second.id), library.state.value.families.keys)
        val restored = ReaderFontLibrary(files, settings)
        restored.initialize()
        assertEquals(listOf(second), restored.state.value.fonts)
        library.remove(second.choice)
        assertTrue(files.saved.isEmpty())
        assertTrue(library.state.value.fonts.isEmpty())
        assertTrue(library.state.value.families.isEmpty())
    }

    @Test
    fun aFailedDeleteRestoresTheCatalogAndKeepsTheFontUsable() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val font = library.add(library.prepare(PickedReaderFont("first.ttf", validFontBytes())))
        files.failDelete = true
        assertEquals(
            ReaderFontProblem.DELETE_FAILED,
            assertFailsWith<ReaderFontException> {
                library.remove(font.choice)
            }.problem,
        )
        assertEquals(listOf(font), library.state.value.fonts)
        val restored = ReaderFontLibrary(files, settings)
        restored.initialize()
        assertEquals(listOf(font), restored.state.value.fonts)
        assertNotNull(restored.family(font.choice))
    }

    @Test
    fun alteredOrUnloadableFilesCannotBeRestoredAsTheSelectedFont() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val font = library.add(library.prepare(PickedReaderFont("first.ttf", validFontBytes())))
        files.saved[font.id] = validFontBytes("변조된 글꼴")
        assertNull(ReaderFontLibrary(files, settings).familyOrNull(font.choice))
        files.saved[font.id] = validFontBytes()
        files.loadable = false
        assertNull(ReaderFontLibrary(files, settings).familyOrNull(font.choice))
    }

    @Test
    fun addedFontSurvivesLibraryRecreationAndDuplicateFilesReuseTheSameEntry() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val bytes = validFontBytes()
        val candidate = library.prepare(PickedReaderFont("first.ttf", bytes))
        assertEquals("테스트 글꼴", candidate.info.name)
        bytes.fill(0)
        val added = library.add(candidate)
        assertContentEquals(validFontBytes(), files.saved.getValue(added.id))
        val restored = ReaderFontLibrary(files, settings)
        restored.initialize()
        assertEquals(listOf(added), restored.state.value.fonts)
        assertNotNull(restored.family(added.choice))
        val duplicate = restored.prepare(PickedReaderFont("renamed.otf", validFontBytes()))
        assertEquals(added, restored.add(duplicate))
        assertEquals(1, restored.state.value.fonts.size)
        assertEquals(1, files.saved.size)
    }

    @Test
    fun malformedUnsupportedAndOversizedFilesNeverEnterTheLibrary() = runTest {
        val library = ReaderFontLibrary(TestFontFiles(), ReaderTestSettings())
        for (file in listOf(
            PickedReaderFont("book.pdf", validFontBytes()),
            PickedReaderFont("bad.ttf", ByteArray(24)),
        )) {
            assertEquals(
                ReaderFontProblem.INVALID_FILE,
                assertFailsWith<ReaderFontException> {
                    library.prepare(file)
                }.problem,
            )
        }
        assertEquals(
            ReaderFontProblem.TOO_LARGE,
            assertFailsWith<ReaderFontException> {
                library.prepare(PickedReaderFont("huge.ttf", ByteArray(MAX_READER_FONT_BYTES + 1)))
            }.problem,
        )
        assertTrue(library.state.value.fonts.isEmpty())
    }

    @Test
    fun tableOffsetsAndNameRecordsOutsideTheFileAreRejected() = runTest {
        val library = ReaderFontLibrary(TestFontFiles(), ReaderTestSettings())
        for (offset in listOf(20, 24, 158, 160)) {
            val bytes = validFontBytes().apply { this[offset] = 0x7f }
            assertEquals(
                ReaderFontProblem.INVALID_FILE,
                assertFailsWith<ReaderFontException> { library.prepare(PickedReaderFont("bad.ttf", bytes)) }.problem,
            )
        }
    }

    @Test
    fun aFontRejectedByTheNativeLoaderIsNotSaved() = runTest {
        val files = TestFontFiles().apply { loadable = false }
        val library = ReaderFontLibrary(files, ReaderTestSettings())
        assertEquals(
            ReaderFontProblem.INVALID_FILE,
            assertFailsWith<ReaderFontException> {
                library.prepare(PickedReaderFont("bad.ttf", validFontBytes()))
            }.problem,
        )
        assertTrue(files.saved.isEmpty())
    }

    @Test
    fun failedWritesPreserveTheExistingFontAndCatalog() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val first = library.add(library.prepare(PickedReaderFont("first.ttf", validFontBytes())))
        files.failWrite = true
        val second = library.prepare(PickedReaderFont("second.ttf", validFontBytes("다른 글꼴")))
        assertEquals(
            ReaderFontProblem.SAVE_FAILED,
            assertFailsWith<ReaderFontException> {
                library.add(second)
            }.problem,
        )
        assertEquals(listOf(first), library.state.value.fonts)
        val restored = ReaderFontLibrary(files, settings)
        restored.initialize()
        assertEquals(listOf(first), restored.state.value.fonts)
    }

    @Test
    fun aTransientReadFailureKeepsTheCatalogAndCanBeRetried() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val original = ReaderFontLibrary(files, settings)
        val font = original.add(original.prepare(PickedReaderFont("font.ttf", validFontBytes())))
        val restored = ReaderFontLibrary(files, settings)
        files.readFailure = ReaderFontException(ReaderFontProblem.READ_FAILED)
        assertEquals(ReaderFontLoadResult.ReadFailed, restored.load(font.choice))
        assertEquals(listOf(font), restored.state.value.fonts)
        assertTrue(restored.state.value.families.isEmpty())
        files.readFailure = null
        assertIs<ReaderFontLoadResult.Loaded>(restored.load(font.choice))
        assertEquals(listOf(font), restored.state.value.fonts)
    }

    @Test
    fun aFailedExistenceProbeDoesNotRemoveTheSavedFont() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val original = ReaderFontLibrary(files, settings)
        val font = original.add(original.prepare(PickedReaderFont("font.ttf", validFontBytes())))
        files.existsFailure = ReaderFontException(ReaderFontProblem.READ_FAILED)
        files.readFailure = ReaderFontException(ReaderFontProblem.READ_FAILED)
        val restored = ReaderFontLibrary(files, settings)
        assertEquals(ReaderFontLoadResult.ReadFailed, restored.load(font.choice))
        assertEquals(listOf(font), restored.state.value.fonts)
        files.existsFailure = null
        files.readFailure = null
        assertIs<ReaderFontLoadResult.Loaded>(restored.load(font.choice))
    }

    @Test
    fun missingInvalidAndUnreadableFontsHaveDifferentLoadResults() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val original = ReaderFontLibrary(files, settings)
        val font = original.add(original.prepare(PickedReaderFont("font.ttf", validFontBytes())))
        files.saved.remove(font.id)
        assertEquals(ReaderFontLoadResult.Missing, ReaderFontLibrary(files, settings).load(font.choice))
        files.saved[font.id] = byteArrayOf(1)
        assertEquals(ReaderFontLoadResult.Invalid, ReaderFontLibrary(files, settings).load(font.choice))
        files.saved[font.id] = validFontBytes()
        files.loadable = false
        assertEquals(ReaderFontLoadResult.Invalid, ReaderFontLibrary(files, settings).load(font.choice))
        files.loadFailure = ReaderFontException(ReaderFontProblem.READ_FAILED)
        assertEquals(ReaderFontLoadResult.ReadFailed, ReaderFontLibrary(files, settings).load(font.choice))
    }

    @Test
    fun anOversizedFontIsInvalidRatherThanTemporarilyUnreadable() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val original = ReaderFontLibrary(files, settings)
        val font = original.add(original.prepare(PickedReaderFont("font.ttf", validFontBytes())))
        files.readFailure = ReaderFontException(ReaderFontProblem.TOO_LARGE)
        assertEquals(ReaderFontLoadResult.Invalid, ReaderFontLibrary(files, settings).load(font.choice))
    }

    @Test
    fun cancellationIsNotConvertedToAFontFailure() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val original = ReaderFontLibrary(files, settings)
        val font = original.add(original.prepare(PickedReaderFont("font.ttf", validFontBytes())))
        files.existsFailure = CancellationException("cancel probe")
        assertFailsWith<CancellationException> { ReaderFontLibrary(files, settings).load(font.choice) }
        files.existsFailure = null
        files.readFailure = CancellationException("cancel read")
        assertFailsWith<CancellationException> { ReaderFontLibrary(files, settings).load(font.choice) }
    }

    @Test
    fun missingFilesAndCorruptedCatalogDoNotPreventOpeningTheReader() = runTest {
        val files = TestFontFiles()
        val settings = ReaderTestSettings()
        val library = ReaderFontLibrary(files, settings)
        val font = library.add(library.prepare(PickedReaderFont("first.ttf", validFontBytes())))
        files.saved.clear()
        val restored = ReaderFontLibrary(files, settings)
        restored.initialize()
        assertTrue(restored.state.value.loaded)
        assertTrue(restored.state.value.fonts.isEmpty())
        assertNull(restored.familyOrNull(font.choice))
        settings.putString("readerAddedFonts", "not-json")
        val corrupted = ReaderFontLibrary(files, settings)
        corrupted.initialize()
        assertTrue(corrupted.state.value.loaded)
        assertTrue(corrupted.state.value.fonts.isEmpty())
    }
}

internal class TestFontFiles : ReaderFontFiles {
    val saved = mutableMapOf<String, ByteArray>()
    var loadable = true
    var failWrite = false
    var failDelete = false
    var existsFailure: Exception? = null
    var readFailure: Exception? = null
    var loadFailure: Exception? = null
    override suspend fun exists(id: String): Boolean {
        existsFailure?.let { throw it }
        return id in saved
    }
    override suspend fun read(id: String): ByteArray? {
        readFailure?.let { throw it }
        return saved[id]
    }
    override suspend fun write(id: String, bytes: ByteArray) {
        check(!failWrite)
        saved[id] = bytes.copyOf()
    }
    override suspend fun delete(id: String) {
        check(!failDelete)
        saved.remove(id)
    }
    override suspend fun loadFamily(id: String, bytes: ByteArray): FontFamily? {
        loadFailure?.let { throw it }
        return if (loadable) FontFamily.Default else null
    }
    override fun sha256(bytes: ByteArray) = bytes.contentHashCode().toUInt().toString(16).padStart(64, '0')
}

internal fun validFontBytes(name: String = "테스트 글꼴"): ByteArray {
    val text = name.flatMap { listOf((it.code ushr 8).toByte(), it.code.toByte()) }.toByteArray()
    val bytes = ByteArray(156 + 18 + text.size)
    fun u16(offset: Int, value: Int) {
        bytes[offset] = (value ushr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }
    fun u32(offset: Int, value: Int) {
        u16(offset, value ushr 16)
        u16(offset + 2, value and 65535)
    }
    u32(0, 65536)
    u16(4, 5)
    for ((index, tag) in listOf("cmap", "head", "maxp", "glyf", "name").withIndex()) {
        val row = 12 + index * 16
        tag.encodeToByteArray().copyInto(bytes, row)
        u32(row + 8, 92 + index * 16)
        u32(row + 12, if (tag == "name") 18 + text.size else 16)
    }
    u16(158, 1)
    u16(160, 18)
    u16(162, 3)
    u16(164, 1)
    u16(166, 0x412)
    u16(168, 4)
    u16(170, text.size)
    text.copyInto(bytes, 174)
    return bytes
}
