package com.yeobaek.core.config

import com.yeobaek.core.update.UpdatePolicyPlatform
import com.yeobaek.data.local.PatchNotePreferences
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PatchNotePreferencesTest {
    @Test
    fun publishesFetchedNoteToAnExistingHomeCollector() = runTest {
        val preferences = PatchNotePreferences(ReaderTestSettings())
        val notes = mutableListOf<PatchNote?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").collect { notes.add(it) }
        }

        assertNull(notes.single())
        preferences.save(noteConfig())

        assertEquals(listOf(null, "release-1.6.0"), notes.map { it?.id })
    }

    @Test
    fun keepsAcknowledgementAfterRefetchAndAppRestart() = runTest {
        val settings = ReaderTestSettings()
        val preferences = PatchNotePreferences(settings)
        preferences.save(noteConfig())
        val note = assertNotNull(preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first())

        preferences.acknowledge(note.id)
        preferences.save(noteConfig())

        assertTrue(note.id in preferences.acknowledgedIds.value)
        val restarted = PatchNotePreferences(settings)
        assertEquals(note, restarted.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first())
        assertTrue(note.id in restarted.acknowledgedIds.value)
    }

    @Test
    fun showsCachedNoteAsSoonAsTheTargetVersionIsInstalled() = runTest {
        val settings = ReaderTestSettings()
        val beforeUpdate = PatchNotePreferences(settings)
        beforeUpdate.save(noteConfig())
        assertNull(beforeUpdate.observeFor(UpdatePolicyPlatform.ANDROID, "1.5.0").first())

        val afterUpdate = PatchNotePreferences(settings)
        assertEquals("release-1.6.0", afterUpdate.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first()?.id)
    }

    @Test
    fun removesPendingNoteWhenRemoteConfigDisablesIt() = runTest {
        val preferences = PatchNotePreferences(ReaderTestSettings())
        val notes = mutableListOf<PatchNote?>()
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
            preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").collect { notes.add(it) }
        }
        preferences.save(noteConfig())

        preferences.save("""{"enabled":false}""")

        assertEquals(listOf(null, "release-1.6.0", null), notes.map { it?.id })
    }

    private fun noteConfig(): String = """
        {
          "enabled": true,
          "id": "release-1.6.0",
          "targets": {"android": "1.6.0"},
          "title": "업데이트 소식",
          "changes": [{"title": "개선", "body": "더 편리해졌어요."}]
        }
    """.trimIndent()
}
