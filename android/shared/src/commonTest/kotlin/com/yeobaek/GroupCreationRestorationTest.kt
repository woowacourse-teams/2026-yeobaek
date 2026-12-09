package com.yeobaek

import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModelStore
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.NoOpAnalyticsClient
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.crashlytics.CrashSink
import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.model.BookModel
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.group.create.CreateState
import com.yeobaek.feature.group.create.CreateStep
import com.yeobaek.feature.group.create.CreateViewModel
import com.yeobaek.reader.ReaderTestRepositories
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain

@OptIn(ExperimentalCoroutinesApi::class)
class GroupCreationRestorationTest {
    @Test
    fun restoredGroupCreationCannotResubmitAnUncertainPost() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val store = ViewModelStore()
        val saved = SavedStateHandle()
        var posts = 0
        val repositories = ReaderTestRepositories()
        val groups = object : GroupRepository by repositories {
            override suspend fun createGroup(groupName: String, bookId: Long) {
                posts++
                throw ApiException(ApiFailureKind.TIMEOUT)
            }
        }
        val books = object : BookRepository by repositories {
            override suspend fun getBooks(keyword: String) = listOf(BookModel(id = 11, title = "데미안"))
        }
        fun newModel(state: SavedStateHandle) = CreateViewModel(
            state,
            groups,
            books,
            CrashReporter(true, QuietSink),
            AnalyticsTracker(NoOpAnalyticsClient),
        )
        try {
            val original = newModel(saved)
            store.put("create", original)
            runCurrent()
            original.selectBook(original.uiState.bookList.single())
            runCurrent()
            original.moveToGroupName()
            original.updateGroupNameValue("독서 모임")
            original.createGroup()
            runCurrent()
            assertEquals(
                ApiRecovery.CHECK_RESULT,
                assertIs<CreateState.Failure>(original.uiState.createState).error.recovery,
            )
            val restoredState = SavedStateHandle(saved.keys().associateWith { saved.get<Any?>(it) })
            store.clear()

            val restored = newModel(restoredState)
            store.put("create", restored)
            runCurrent()
            assertEquals(CreateStep.GroupName, restored.uiState.step)
            assertEquals("독서 모임", restored.uiState.groupNameValue)
            restored.createGroup()
            runCurrent()

            assertEquals(1, posts, "Restoration must preserve the uncertain creation guard")
            assertEquals(
                ApiRecovery.CHECK_RESULT,
                assertIs<CreateState.Failure>(restored.uiState.createState).error.recovery,
            )
            restored.updateGroupNameValue("수정한 모임")
            restored.createGroup()
            runCurrent()
            assertEquals(1, posts)
        } finally {
            store.clear()
            Dispatchers.resetMain()
        }
    }

    private object QuietSink : CrashSink {
        override fun log(message: String) = Unit
        override fun setCustomKeys(values: Map<String, Any>) = Unit
        override fun recordException(throwable: Throwable) = Unit
    }
}
