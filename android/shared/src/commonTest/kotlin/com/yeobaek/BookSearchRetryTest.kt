package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.model.BookModel
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.feature.group.create.CreateViewModel
import com.yeobaek.feature.onboarding.selectbook.OnboardingViewModel
import com.yeobaek.reader.ReaderTestRepositories
import com.yeobaek.reader.UnusedPublicRoomRepository
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class BookSearchRetryTest {
    @Test
    fun onboardingAndGroupCreationRetryTheSameQueryWithoutClearingInput() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        try {
            val books = Books()
            val reporter = CrashReporter(isDebug = true, sink = QuietSink)
            val analytics = AnalyticsTracker(NoOpAnalyticsClient)
            val onboarding = OnboardingViewModel(books, UnusedPublicRoomRepository, reporter, analytics)
            val create = CreateViewModel(SavedStateHandle(), ReaderTestRepositories(), books, reporter, analytics)
            store.put("onboarding", onboarding)
            store.put("create", create)
            advanceUntilIdle()
            books.failure = ApiException(ApiFailureKind.CONNECTION)
            onboarding.updateSearchTextValue("데미안")
            create.updateSearchTextValue("데미안")
            advanceUntilIdle()
            assertIs<com.yeobaek.feature.onboarding.selectbook.SearchState.Failure>(onboarding.uiState.searchState)
            assertIs<com.yeobaek.feature.group.create.SearchState.Failure>(create.uiState.searchState)
            books.failure = null
            onboarding.retryBooks()
            onboarding.retryBooks()
            create.retryBooks()
            create.retryBooks()
            advanceUntilIdle()
            assertEquals("데미안", onboarding.uiState.searchTextValue)
            assertEquals("데미안", create.uiState.searchTextValue)
            assertIs<com.yeobaek.feature.onboarding.selectbook.SearchState.Success>(onboarding.uiState.searchState)
            assertIs<com.yeobaek.feature.group.create.SearchState.Success>(create.uiState.searchState)
            assertEquals(listOf("", "", "데미안", "데미안", "데미안", "데미안"), books.queries)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private class Books : BookRepository by ReaderTestRepositories() {
        val queries = mutableListOf<String>()
        var failure: Exception? = null
        override suspend fun getBooks(keyword: String): List<BookModel> {
            queries += keyword
            failure?.let { throw it }
            return listOf(BookModel(id = 11, title = "데미안"))
        }
    }

    private object QuietSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) = Unit
    }
}
