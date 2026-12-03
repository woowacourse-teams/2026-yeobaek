package com.yeobaek

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.readingprogress.ReadingProgress
import com.yeobaek.core.readingprogress.ReadingProgressAccountChangedException
import com.yeobaek.core.readingprogress.ReadingProgressKey
import com.yeobaek.core.readingprogress.ReadingProgressStore
import com.yeobaek.core.readingprogress.ReadingProgressSyncCoordinator
import com.yeobaek.core.readingprogress.ReadingSpace
import com.yeobaek.data.api.createUserApi
import com.yeobaek.data.local.UserPreferences
import com.yeobaek.data.repositoryImpl.remote.UserRepositoryImpl
import com.yeobaek.reader.ReaderTestSettings
import de.jensklingenberg.ktorfit.Ktorfit
import de.jensklingenberg.ktorfit.converter.ResponseConverterFactory
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.serialization.kotlinx.json.json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

@OptIn(ExperimentalCoroutinesApi::class)
class UserRepositoryReadingProgressCleanupTest {
    @Test
    fun successfulDeletionRemovesSyncedAndPendingHistoryOnlyForTheDeletedMember() = runTest {
        withFixture { fixture ->
            fixture.store.checkpoint(KEY, 170, 17)
            val synced = fixture.store.checkpoint(SYNCED_KEY, 340, 34)
            fixture.store.acknowledge(SYNCED_KEY, synced.revision)
            val other = fixture.store.checkpoint(OTHER_MEMBER_KEY, 480, 48)

            fixture.repository.deleteAccount()

            assertNull(fixture.preferences.getUserId())
            assertNull(fixture.store.get(KEY))
            assertNull(fixture.store.get(SYNCED_KEY))
            assertEquals(other, fixture.store.get(OTHER_MEMBER_KEY))
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
            assertEquals(1, fixture.requests.size)
        }
    }

    @Test
    fun failedServerDeletionPreservesIdentityAndLocalHistory() = runTest {
        withFixture(status = HttpStatusCode.InternalServerError) { fixture ->
            val original = fixture.store.checkpoint(KEY, 170, 17)

            val failure = assertFailsWith<ApiException> { fixture.repository.deleteAccount() }
            assertEquals(ApiFailureKind.SERVER, failure.kind)
            assertEquals(500, failure.statusCode)

            assertEquals(7, fixture.preferences.getUserId())
            assertEquals(original, fixture.store.get(KEY))
            assertTrue(fixture.store.removedMembers.isEmpty())
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
            assertEquals(1, fixture.requests.size)
        }
    }

    @Test
    fun accountDeletionWaitsForAcceptedWritesBeforeRemovingHistory() = runTest {
        withFixture { fixture ->
            val gate = CompletableDeferred<Unit>()
            fixture.store.beforeCheckpoint = { gate.await() }
            val checkpoint = fixture.coordinator.queueCheckpoint(KEY, 170, 17)
            runCurrent()

            val deletion = async { fixture.repository.deleteAccount() }
            fixture.preferences.userId.first { it == null }

            assertNull(fixture.preferences.getUserId())
            assertFalse(deletion.isCompleted)
            gate.complete(Unit)
            runCurrent()
            deletion.await()

            assertNull(fixture.store.get(KEY))
            assertEquals(listOf("write:7", "remove:7"), fixture.store.operations)
            assertFailsWith<ReadingProgressAccountChangedException> { checkpoint.await() }
            assertFailsWith<ReadingProgressAccountChangedException> {
                fixture.coordinator.queueCheckpoint(KEY, 340, 34).await()
            }
            assertNull(fixture.store.get(KEY))
        }
    }

    @Test
    fun failedCleanupSurvivesRestartAndRetriesWithoutDeletingTheServerAccountAgain() = runTest {
        val settings = ReaderTestSettings()
        val store = Store()
        val failure = IllegalStateException("database unavailable")
        store.checkpoint(KEY, 170, 17)
        val other = store.checkpoint(OTHER_MEMBER_KEY, 340, 34)
        store.beforeRemoval = { throw failure }
        withFixture(settings = settings, store = store) { fixture ->
            fixture.repository.deleteAccount()

            assertNull(fixture.preferences.getUserId())
            assertNotNull(store.get(KEY))
            assertEquals(setOf(7), fixture.preferences.pendingReadingProgressDeletions())
            assertEquals(failure.message, assertIs<IllegalStateException>(fixture.cleanupFailures.single()).message)
            assertEquals(1, fixture.requests.size)
        }

        store.beforeRemoval = {}
        withFixture(settings = settings, store = store, initialMember = 8) { restarted ->
            assertEquals(setOf(7), restarted.preferences.pendingReadingProgressDeletions())

            restarted.repository.retryPendingReadingProgressCleanup()

            assertNull(store.get(KEY))
            assertEquals(other, store.get(OTHER_MEMBER_KEY))
            assertEquals(8, restarted.preferences.getUserId())
            assertTrue(restarted.preferences.pendingReadingProgressDeletions().isEmpty())
            assertTrue(restarted.requests.isEmpty())
        }
    }

    @Test
    fun concurrentCleanupRetriesDoNotRepeatCompletedRemoval() = runTest {
        withFixture { fixture ->
            fixture.store.checkpoint(KEY, 170, 17)
            fixture.store.beforeRemoval = { error("database unavailable") }
            fixture.repository.deleteAccount()
            val gate = CompletableDeferred<Unit>()
            fixture.store.beforeRemoval = { gate.await() }
            val first = async { fixture.repository.retryPendingReadingProgressCleanup() }
            val second = async { fixture.repository.retryPendingReadingProgressCleanup() }
            runCurrent()

            gate.complete(Unit)
            runCurrent()
            first.await()
            second.await()

            assertEquals(listOf(7), fixture.store.removedMembers)
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
            assertEquals(1, fixture.requests.size)
        }
    }

    @Test
    fun cancellationAfterServerDeletionKeepsTheCleanupRequestRetryable() = runTest {
        withFixture { fixture ->
            fixture.store.checkpoint(KEY, 170, 17)
            val gate = CompletableDeferred<Unit>()
            fixture.store.beforeRemoval = { gate.await() }
            val deletion = async { fixture.repository.deleteAccount() }
            fixture.preferences.userId.first { it == null }
            assertNull(fixture.preferences.getUserId())
            assertEquals(setOf(7), fixture.preferences.pendingReadingProgressDeletions())

            deletion.cancelAndJoin()
            gate.complete(Unit)
            runCurrent()

            assertTrue(fixture.cleanupFailures.isEmpty())
            assertEquals(setOf(7), fixture.preferences.pendingReadingProgressDeletions())
            fixture.repository.retryPendingReadingProgressCleanup()
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
            assertNull(fixture.store.get(KEY))
            assertEquals(1, fixture.requests.size)
        }
    }

    @Test
    fun accountChangeDuringServerDeletionDoesNotClearTheNewIdentityOrItsHistory() = runTest {
        withFixture(beforeDelete = { it.saveUser(8, "Other reader") }) { fixture ->
            fixture.store.checkpoint(KEY, 170, 17)
            val other = fixture.store.checkpoint(OTHER_MEMBER_KEY, 340, 34)

            fixture.repository.deleteAccount()

            assertEquals(8, fixture.preferences.getUserId())
            assertNull(fixture.store.get(KEY))
            assertEquals(other, fixture.store.get(OTHER_MEMBER_KEY))
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
        }
    }

    @Test
    fun diagnosticFailureDoesNotTurnSuccessfulServerDeletionIntoFailure() = runTest {
        withFixture(reportFailure = { error("diagnostics unavailable") }) { fixture ->
            fixture.store.checkpoint(KEY, 170, 17)
            fixture.store.beforeRemoval = { error("database unavailable") }

            fixture.repository.deleteAccount()

            assertNull(fixture.preferences.getUserId())
            assertEquals(1, fixture.cleanupFailures.size)
            assertEquals(setOf(7), fixture.preferences.pendingReadingProgressDeletions())
            fixture.store.beforeRemoval = {}
            fixture.repository.retryPendingReadingProgressCleanup()
            assertNull(fixture.store.get(KEY))
            assertTrue(fixture.preferences.pendingReadingProgressDeletions().isEmpty())
            assertEquals(1, fixture.requests.size)
        }
    }

    private suspend fun TestScope.withFixture(
        status: HttpStatusCode = HttpStatusCode.NoContent,
        settings: ReaderTestSettings = ReaderTestSettings(),
        store: Store = Store(),
        initialMember: Int? = 7,
        beforeDelete: suspend (UserPreferences) -> Unit = {},
        reportFailure: (Exception) -> Unit = {},
        block: suspend (Fixture) -> Unit,
    ) {
        val preferences = UserPreferences(settings)
        initialMember?.let { preferences.saveUser(it, "Reader") }
        val requests = mutableListOf<String>()
        val cleanupFailures = mutableListOf<Exception>()
        val client = HttpClient(
            MockEngine { request ->
                assertEquals(HttpMethod.Delete, request.method)
                assertEquals("/api/members/me", request.url.encodedPath)
                requests.add(request.url.encodedPath)
                beforeDelete(preferences)
                respond("", status)
            },
        ) {
            install(ContentNegotiation) { json() }
        }
        try {
            val api = Ktorfit.Builder().baseUrl("https://example.test/").httpClient(client)
                .converterFactories(ResponseConverterFactory()).build().createUserApi()
            val coordinator = ReadingProgressSyncCoordinator(
                preferences.userId,
                store,
                { CompletableDeferred<Int>().await() },
                backgroundScope,
            )
            val repository = UserRepositoryImpl(api, preferences, coordinator) { exception ->
                cleanupFailures.add(exception)
                reportFailure(exception)
            }
            runCurrent()
            block(Fixture(preferences, store, coordinator, repository, requests, cleanupFailures))
        } finally {
            client.close()
        }
    }

    private data class Fixture(
        val preferences: UserPreferences,
        val store: Store,
        val coordinator: ReadingProgressSyncCoordinator,
        val repository: UserRepositoryImpl,
        val requests: MutableList<String>,
        val cleanupFailures: MutableList<Exception>,
    )

    private class Store : ReadingProgressStore {
        private val rows = mutableMapOf<ReadingProgressKey, ReadingProgress>()
        var beforeCheckpoint: suspend () -> Unit = {}
        var beforeRemoval: suspend () -> Unit = {}
        val removedMembers = mutableListOf<Int>()
        val operations = mutableListOf<String>()

        override suspend fun checkpoint(
            key: ReadingProgressKey,
            passageId: Long,
            passageSequence: Int,
        ): ReadingProgress {
            beforeCheckpoint()
            val previous = rows[key]
            val progress = ReadingProgress(
                key,
                passageId,
                passageSequence,
                (previous?.revision ?: 0) + 1,
                previous?.syncedRevision ?: 0,
            )
            rows[key] = progress
            operations.add("write:${key.memberId}")
            return progress
        }

        override suspend fun get(key: ReadingProgressKey): ReadingProgress? = rows[key]

        override suspend fun snapshot(memberId: Int, space: ReadingSpace, spaceId: Long): List<ReadingProgress> =
            rows.values.filter { it.key.memberId == memberId && it.key.space == space && it.key.spaceId == spaceId }

        override suspend fun pending(memberId: Int): List<ReadingProgress> =
            rows.values.filter { it.key.memberId == memberId && it.pending }

        override suspend fun acknowledge(key: ReadingProgressKey, revision: Long) {
            val progress = assertNotNull(rows[key])
            if (progress.revision == revision) rows[key] = progress.copy(syncedRevision = revision)
        }

        override suspend fun removeMember(memberId: Int) {
            beforeRemoval()
            rows.keys.removeAll { it.memberId == memberId }
            removedMembers.add(memberId)
            operations.add("remove:$memberId")
        }
    }

    private companion object {
        val KEY = ReadingProgressKey(7, ReadingSpace.GROUP, 2, 11)
        val SYNCED_KEY = ReadingProgressKey(7, ReadingSpace.PUBLIC_ROOM, 3, 12)
        val OTHER_MEMBER_KEY = KEY.copy(memberId = 8)
    }
}
