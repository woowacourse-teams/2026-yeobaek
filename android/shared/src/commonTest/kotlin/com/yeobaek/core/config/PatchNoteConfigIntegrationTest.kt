package com.yeobaek.core.config

import com.yeobaek.core.update.UpdatePolicyPlatform
import com.yeobaek.data.local.PatchNotePreferences
import com.yeobaek.data.repositoryImpl.remote.AppConfigRepositoryImpl
import com.yeobaek.reader.ReaderTestSettings
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class PatchNoteConfigIntegrationTest {
    @Test
    fun foregroundRetriesFailedInitializationAndReceivesPatchNote() = runTest {
        val source = TestConfigSource().apply { failInitialization = true }
        val preferences = PatchNotePreferences(ReaderTestSettings())
        val repository = AppConfigRepositoryImpl(source, patchNotePreferences = preferences)
        val startup = AppConfigStartup(repository, backgroundScope)
        startup.onForeground()
        runCurrent()
        assertTrue(startup.isReady.value)
        assertFalse(repository.state.value.isInitialized)
        assertEquals(0, source.events.subscriptionCount.value)

        source.failInitialization = false
        source.pendingNote = noteConfig()
        startup.onForeground()
        runCurrent()

        assertTrue(repository.state.value.isInitialized)
        assertEquals(1, source.fetchCount)
        assertEquals(1, source.events.subscriptionCount.value)
        assertEquals(NOTE_ID, preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first()?.id)
    }

    @Test
    fun foregroundRetriesTimedOutInitializationWithoutBlockingTheApp() = runTest {
        val source = TestConfigSource().apply { initializationDelayMillis = 2_000 }
        val preferences = PatchNotePreferences(ReaderTestSettings())
        val repository = AppConfigRepositoryImpl(source, patchNotePreferences = preferences)
        val startup = AppConfigStartup(repository, backgroundScope)
        startup.onForeground()
        runCurrent()
        assertFalse(startup.isReady.value)
        advanceTimeBy(1_000)
        runCurrent()
        assertTrue(startup.isReady.value)
        assertFalse(repository.state.value.isInitialized)

        source.initializationDelayMillis = 0
        source.pendingNote = noteConfig()
        startup.onForeground()
        runCurrent()

        assertTrue(repository.state.value.isInitialized)
        assertEquals(1, source.fetchCount)
        assertEquals(1, source.events.subscriptionCount.value)
        assertEquals(NOTE_ID, preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first()?.id)
    }

    @Test
    fun repeatedForegroundEventsKeepOneRealtimeListener() = runTest {
        val source = TestConfigSource()
        val repository = AppConfigRepositoryImpl(source)
        val startup = AppConfigStartup(repository, backgroundScope)
        repeat(3) { startup.onForeground() }
        runCurrent()
        assertEquals(1, source.fetchCount)

        repeat(3) { startup.onForeground() }
        runCurrent()

        assertEquals(1, source.events.subscriptionCount.value)
        assertTrue(repository.state.value.isInitialized)
    }

    @Test
    fun realtimeEventActivatesPatchNoteForAnExistingSubscriber() = runTest {
        val source = TestConfigSource()
        val preferences = PatchNotePreferences(ReaderTestSettings())
        val repository = AppConfigRepositoryImpl(source, patchNotePreferences = preferences)
        val notes = mutableListOf<PatchNote?>()
        backgroundScope.launch {
            preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").collect { notes.add(it) }
        }
        AppConfigStartup(repository, backgroundScope).onForeground()
        runCurrent()
        assertTrue(notes.isNotEmpty())
        assertTrue(notes.all { it == null })

        source.pendingNote = noteConfig()
        source.events.emit(ConfigUpdateEvent.Updated)
        runCurrent()

        assertEquals(listOf(NOTE_ID), notes.filterNotNull().map { it.id })
    }

    @Test
    fun realtimeNoteReceivedWithoutSubscribersIsAvailableOnReturnAndKeepsAcknowledgement() = runTest {
        val source = TestConfigSource()
        val settings = ReaderTestSettings()
        val preferences = PatchNotePreferences(settings)
        val repository = AppConfigRepositoryImpl(source, patchNotePreferences = preferences)
        AppConfigStartup(repository, backgroundScope).onForeground()
        runCurrent()

        source.pendingNote = noteConfig()
        source.events.emit(ConfigUpdateEvent.Updated)
        runCurrent()
        val note = preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first()
        assertEquals(NOTE_ID, note?.id)

        preferences.acknowledge(NOTE_ID)
        source.pendingNote = noteConfig().replace("업데이트 소식", "업데이트 안내")
        source.events.emit(ConfigUpdateEvent.Updated)
        runCurrent()

        assertEquals("업데이트 안내", preferences.observeFor(UpdatePolicyPlatform.ANDROID, "1.6.0").first()?.title)
        assertTrue(NOTE_ID in preferences.acknowledgedIds.value)
        assertTrue(NOTE_ID in PatchNotePreferences(settings).acknowledgedIds.value)
    }

    private class TestConfigSource : RemoteConfigDataSource {
        private var defaults: Map<String, Any> = emptyMap()
        private var activeNote: String? = null
        var pendingNote: String? = null
        var failInitialization = false
        var initializationDelayMillis = 0L
        var fetchCount = 0
        val events = MutableSharedFlow<ConfigUpdateEvent>()

        override suspend fun initialize(defaults: Map<String, Any>) {
            delay(initializationDelayMillis)
            if (failInitialization) error("설정 초기화 실패")
            this.defaults = defaults
        }

        override suspend fun fetch() {
            fetchCount++
        }

        override suspend fun activate(): Boolean {
            val fetched = pendingNote ?: return false
            activeNote = fetched
            pendingNote = null
            return true
        }

        override fun getValue(key: String): ConfigParameterValue {
            val note = activeNote
            return if (key == RemoteConfigKeys.PATCH_NOTE && note != null) {
                ConfigParameterValue(note, ConfigValueSource.REMOTE)
            } else {
                ConfigParameterValue(defaults.getValue(key).toString(), ConfigValueSource.DEFAULT)
            }
        }

        override fun getFetchInfo(): ConfigFetchInfo = ConfigFetchInfo(null, ConfigFetchStatus.SUCCESS)

        override fun updates(): Flow<ConfigUpdateEvent> = events
    }

    private fun noteConfig(): String = """
        {
          "enabled": true,
          "id": "$NOTE_ID",
          "targets": {"android": "1.6.0"},
          "title": "업데이트 소식",
          "changes": [{"title": "개선", "body": "더 편리해졌어요."}]
        }
    """.trimIndent()

    private companion object {
        const val NOTE_ID = "release-1.6.0"
    }
}
