package com.yeobaek

import com.yeobaek.core.readersettings.ReaderFont
import com.yeobaek.core.readersettings.isReady
import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class ReaderFontReadinessTest {
    @Test
    fun builtInFontsDoNotWaitForTheAddedFontLibrary() {
        for (font in ReaderFont.BuiltIn.entries) {
            assertTrue(font.isReady(emptySet()), "$font must show the loaded reader immediately")
        }
    }

    @Test
    fun addedFontsWaitForTheirOwnFileToBeLoaded() {
        val font = ReaderFont.Added("a".repeat(64))
        assertFalse(font.isReady(emptySet()))
        assertFalse(font.isReady(setOf("b".repeat(64))))
        assertTrue(font.isReady(setOf(font.id)))
    }
}
