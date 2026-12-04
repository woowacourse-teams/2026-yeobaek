package com.yeobaek.feature.group.create

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.createSavedStateHandle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.BookCardContext
import com.yeobaek.core.analytics.BookDetailConfirmed
import com.yeobaek.core.analytics.BookDetailEntryPoint
import com.yeobaek.core.analytics.BookDetailVisit
import com.yeobaek.core.analytics.BookListExposure
import com.yeobaek.core.analytics.BookListMetadataViewed
import com.yeobaek.core.analytics.BookListVisitTracker
import com.yeobaek.core.analytics.BookMetadataSection
import com.yeobaek.core.analytics.BookSearchEntryPoint
import com.yeobaek.core.analytics.BookSearchTracker
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.analytics.GroupCreateAbandoned
import com.yeobaek.core.analytics.GroupCreateBookSelected
import com.yeobaek.core.analytics.GroupCreateInitiated
import com.yeobaek.core.analytics.GroupCreateSubmitted
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.GroupRepository
import com.yeobaek.feature.book.detail.BookDetailState
import com.yeobaek.feature.group.create.model.SelectBookUiModel
import com.yeobaek.feature.group.create.model.toUiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.time.Duration.Companion.milliseconds
import kotlin.uuid.Uuid
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.yeobaek.feature.book.detail.model.toUiModel as toBookDetailUiModel

class CreateViewModel(
    private val savedStateHandle: SavedStateHandle,
    private val groupRepository: GroupRepository,
    private val bookRepository: BookRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {
    var uiState by mutableStateOf(
        CreateUiState(groupNameValue = savedStateHandle.get<String>(GROUP_NAME_KEY).orEmpty().take(20)),
    )
        private set

    val attemptId = savedStateHandle.get<String>(ATTEMPT_ID_KEY) ?: Uuid.random().toString().also {
        savedStateHandle[ATTEMPT_ID_KEY] = it
        analyticsTracker.track(GroupCreateInitiated(it))
    }
    val bookListTracker = BookListVisitTracker(
        BookDetailEntryPoint.GROUP_CREATE,
        { analyticsTracker.track(it, mapOf("group_create_attempt_id" to attemptId)) },
    )
    var detailVisit = BookDetailVisit()
        private set

    private var initJob: Job? = null
    private var searchJob: Job? = null
    private var bookDetailJob: Job? = null
    val bookSearchTracker = BookSearchTracker(BookSearchEntryPoint.GROUP_CREATE, { analyticsTracker.track(it) })

    init {
        initBookList()
    }

    fun initBookList() {
        if (initJob?.isActive == true) return
        uiState = uiState.copy(
            bookState = BookState.Loading,
        )

        initJob = viewModelScope.launch {
            try {
                val groups = bookRepository.getBooks()
                val books = groups.map { book -> book.toUiModel() }
                val selectedBook = books.firstOrNull { book ->
                    book.id == savedStateHandle.get<Long>(SELECTED_BOOK_ID_KEY)
                }
                val savedStep = savedStateHandle.get<String>(CREATE_STEP_KEY)
                uiState = uiState.copy(
                    bookList = books,
                    selectedBook = selectedBook,
                    step = when {
                        selectedBook == null -> CreateStep.BookSelection
                        savedStep == CreateStep.GroupName.name -> CreateStep.GroupName
                        savedStep == CreateStep.BookDetail.name -> CreateStep.BookDetail
                        else -> CreateStep.BookSelection
                    },
                    bookState = BookState.Success,
                )
                if (uiState.step == CreateStep.BookDetail) {
                    selectedBook?.let { loadBookDetail(it.id) }
                }
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.GROUP_CREATE,
                        operation = CrashOperation.GROUP_BOOKS_LOADED,
                        itemCount = groups.size,
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = crashContext(CrashOperation.GROUP_BOOKS_FAILED),
                )
                uiState = uiState.copy(
                    bookState = e.apiError("책 목록을 불러오지 못했어요. 다시 시도해 주세요.").let {
                        BookState.Failure(it.message, it.recovery)
                    },
                    bookList = emptyList(),
                )
            }
        }
    }

    fun updateSearchTextValue(value: String) {
        if (initJob?.isCompleted == false) return
        if (value == uiState.searchTextValue) return
        val searchVersion = bookSearchTracker.queryChanged(value.isNotBlank())

        uiState = uiState.copy(
            searchTextValue = value,
            searchState = SearchState.Loading,
        )
        searchBooks(value, searchVersion)
    }

    fun retryBooks() {
        if (uiState.bookState is BookState.Failure) {
            initBookList()
        } else if (uiState.searchState is SearchState.Failure) {
            searchBooks(uiState.searchTextValue, bookSearchTracker.queryVersion)
        }
    }

    private fun searchBooks(value: String, searchVersion: Long) {
        uiState = uiState.copy(searchState = SearchState.Loading)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            try {
                if (value.isNotBlank()) delay(300.milliseconds)

                val searchBooks = bookRepository.getBooks(value)
                currentCoroutineContext().ensureActive()
                maxSeenBookPosition = 0
                uiState = uiState.copy(
                    bookList = searchBooks.map { book -> book.toUiModel() },
                    searchState = SearchState.Success,
                    searchResultVersion = searchVersion,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                uiState = uiState.copy(
                    searchState = e.apiError("책을 검색하지 못했어요. 다시 시도해 주세요.", inputRequest = true).let {
                        SearchState.Failure(it.message, it.recovery)
                    },
                )
            }
        }
    }

    fun updateGroupNameValue(value: String) {
        if (uiState.createState is CreateState.Loading || uiState.createState is CreateState.Success) return
        val groupName = value.take(20)
        uiState = uiState.copy(
            groupNameValue = groupName,
            createState = if ((uiState.createState as? CreateState.Failure)?.recovery ==
                ApiRecovery.CHECK_RESULT
            ) {
                uiState.createState
            } else {
                CreateState.Idle
            },
            isGroupNameValid = true,
        )
        savedStateHandle[GROUP_NAME_KEY] = groupName
    }

    // 스크롤마다 이벤트를 보내지 않고, 가장 아래까지 본 위치만 기억했다가 화면을 떠날 때 함께 보낸다.
    private var maxSeenBookPosition = 0

    fun onLastVisibleBookChanged(lastVisibleIndex: Int) {
        maxSeenBookPosition = maxOf(maxSeenBookPosition, lastVisibleIndex + 1)
    }

    fun bookListExposure(): BookListExposure? {
        val bookCount = uiState.bookList.size
        if (bookCount == 0) return null

        return BookListExposure(
            bookCount = bookCount,
            maxSeenBookPosition = maxSeenBookPosition,
        )
    }

    fun selectBook(book: SelectBookUiModel) {
        val index = uiState.bookList.indexOfFirst { it.id == book.id }
        val targetBook = uiState.bookList.getOrNull(index) ?: return
        val position = index + 1
        val listVisitId = bookListTracker.selectBook(uiState.bookList.map { it.id }, position)
        savedStateHandle[BOOK_SELECTED_COUNT_KEY] = (savedStateHandle.get<Int>(BOOK_SELECTED_COUNT_KEY) ?: 0) + 1
        detailVisit = BookDetailVisit()
        uiState.searchResultVersion?.let { version ->
            if (uiState.searchState is SearchState.Success) {
                bookSearchTracker.resultsShown(version, uiState.bookList.size)
            }
        }
        uiState = uiState.copy(
            selectedBook = targetBook,
            step = CreateStep.BookDetail,
        )
        savedStateHandle[SELECTED_BOOK_ID_KEY] = targetBook.id
        savedStateHandle[CREATE_STEP_KEY] = CreateStep.BookDetail.name
        analyticsTracker.track(
            GroupCreateBookSelected(
                bookId = targetBook.id,
                bookTitle = targetBook.title,
                attemptId = attemptId,
                card = BookCardContext(
                    position = position,
                    genreBadgeShown = targetBook.genres.any(String::isNotBlank),
                    hashtagsShown = targetBook.hashtags.any { it.trim().trimStart('#').isNotBlank() },
                    listVisitId = listVisitId,
                ),
            ),
            bookSearchTracker.bookSelected(),
        )
        loadBookDetail(targetBook.id)
    }

    fun retryBookDetail() {
        val bookId = uiState.selectedBook?.id ?: return
        loadBookDetail(bookId)
    }

    private fun loadBookDetail(bookId: Long) {
        bookDetailJob?.cancel()
        uiState = uiState.copy(bookDetailState = BookDetailState.Loading)
        bookDetailJob = viewModelScope.launch {
            try {
                val book = bookRepository.getBookDetail(bookId).toBookDetailUiModel()
                if (uiState.selectedBook?.id == bookId && uiState.step == CreateStep.BookDetail) {
                    uiState = uiState.copy(bookDetailState = BookDetailState.Success(book))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (uiState.selectedBook?.id == bookId && uiState.step == CreateStep.BookDetail) {
                    uiState = uiState.copy(
                        bookDetailState = e.apiError("책 정보를 불러오지 못했어요. 다시 시도해 주세요.").let {
                            BookDetailState.Failure(it.message, it.recovery)
                        },
                    )
                }
            }
        }
    }

    fun moveToGroupName() {
        if (uiState.step != CreateStep.BookDetail || uiState.bookDetailState !is BookDetailState.Success) return
        val bookId = uiState.selectedBook?.id ?: return
        analyticsTracker.track(
            BookDetailConfirmed(
                bookId = bookId,
                entryPoint = BookDetailEntryPoint.GROUP_CREATE,
                groupCreateAttemptId = attemptId,
                visit = detailVisit,
            ),
        )
        savedStateHandle[BOOK_CONFIRMED_KEY] = true
        uiState = uiState.copy(step = CreateStep.GroupName)
        savedStateHandle[CREATE_STEP_KEY] = CreateStep.GroupName.name
    }

    fun moveToBookDetail() {
        val selectedBook = uiState.selectedBook ?: return
        detailVisit = BookDetailVisit()
        uiState = uiState.copy(step = CreateStep.BookDetail)
        savedStateHandle[CREATE_STEP_KEY] = CreateStep.BookDetail.name
        if (uiState.bookDetailState !is BookDetailState.Success) {
            loadBookDetail(selectedBook.id)
        }
    }

    fun moveToBookSelection() {
        bookDetailJob?.cancel()
        uiState = uiState.copy(
            step = CreateStep.BookSelection,
            bookDetailState = BookDetailState.Idle,
        )
        savedStateHandle[CREATE_STEP_KEY] = CreateStep.BookSelection.name
    }

    fun onMetadataViewed(section: BookMetadataSection) {
        val book = uiState.selectedBook ?: return
        detailVisit.observe(book.id, BookDetailEntryPoint.GROUP_CREATE.value, section)?.let {
            analyticsTracker.track(it)
        }
    }

    fun onFullyVisibleBooks(bookIds: List<Long>) {
        if (uiState.step != CreateStep.BookSelection) return
        val viewedSections = savedStateHandle.get<List<String>>(BOOK_LIST_METADATA_VIEWED_KEY).orEmpty().toMutableSet()
        if (viewedSections.size == BookMetadataSection.entries.size) return

        val visibleBooks = uiState.bookList.filter { it.id in bookIds }
        BookMetadataSection.entries.forEach { section ->
            if (section.value in viewedSections) return@forEach
            val firstBook = visibleBooks.firstOrNull { book ->
                when (section) {
                    BookMetadataSection.GENRES -> book.genres.any(String::isNotBlank)
                    BookMetadataSection.HASHTAGS -> book.hashtags.any { it.trim().trimStart('#').isNotBlank() }
                }
            } ?: return@forEach
            viewedSections += section.value
            analyticsTracker.track(BookListMetadataViewed(attemptId, firstBook.id, section))
        }
        savedStateHandle[BOOK_LIST_METADATA_VIEWED_KEY] = ArrayList(viewedSections)
    }

    fun abandon() {
        val selectedCount = savedStateHandle.get<Int>(BOOK_SELECTED_COUNT_KEY) ?: 0
        val furthestStep = when {
            savedStateHandle.get<Boolean>(BOOK_CONFIRMED_KEY) == true -> "group_name"
            selectedCount > 0 -> "book_detail"
            else -> "book_selection"
        }
        analyticsTracker.track(
            GroupCreateAbandoned(
                hasName = uiState.groupNameValue.isNotBlank(),
                hasBook = uiState.selectedBook != null,
                attemptId = attemptId,
                step = furthestStep,
                bookSelectedCount = selectedCount,
                bookList = bookListExposure(),
            ),
        )
    }

    fun createGroup() {
        if (createConditionCheck()) return
        if ((uiState.createState as? CreateState.Failure)?.recovery == ApiRecovery.CHECK_RESULT) return

        val selectedBook = uiState.selectedBook
        val selectedBookId = selectedBook?.id
        val groupName = uiState.groupNameValue

        if (uiState.createState is CreateState.Loading || uiState.createState is CreateState.Success) return

        crashReporter.track(
            level = CrashLogLevel.INFO,
            context = CrashContext(
                screen = TrackedScreen.GROUP_CREATE,
                operation = CrashOperation.GROUP_CREATE_STARTED,
                bookId = selectedBookId,
            ),
        )

        uiState = uiState.copy(
            createState = CreateState.Loading,
        )

        viewModelScope.launch {
            try {
                val bookId = selectedBookId ?: throw IllegalArgumentException("선택된 책이 없습니다.")

                groupRepository.createGroup(
                    groupName = groupName,
                    bookId = bookId,
                )

                uiState = uiState.copy(
                    createState = CreateState.Success,
                )
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.GROUP_CREATE,
                        operation = CrashOperation.GROUP_CREATE_SUCCEEDED,
                        bookId = bookId,
                    ),
                )
                analyticsTracker.track(
                    GroupCreateSubmitted(
                        result = EventResult.SUCCESS,
                        attemptId = attemptId,
                        bookId = bookId,
                        bookTitle = selectedBook.title,
                        bookList = bookListExposure(),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = CrashContext(
                        screen = TrackedScreen.GROUP_CREATE,
                        operation = CrashOperation.GROUP_CREATE_FAILED,
                        bookId = selectedBookId,
                    ),
                )
                analyticsTracker.track(
                    GroupCreateSubmitted(
                        result = EventResult.FAILURE,
                        attemptId = attemptId,
                        bookId = selectedBookId,
                        bookTitle = selectedBook?.title,
                        bookList = bookListExposure(),
                    ),
                )
                val error = e.apiError("모임을 만들지 못했어요. 다시 시도해 주세요.", checkCreationResult = true, inputRequest = true)
                uiState = uiState.copy(createState = CreateState.Failure(error.message, error.recovery))
            }
        }
    }

    fun groupNameCheck() {
        val isGroupNameValid = uiState.groupNameValue.isNotBlank()
        uiState = uiState.copy(
            groupNameValue = if (isGroupNameValid) uiState.groupNameValue else "",
            isGroupNameValid = isGroupNameValid,
        )
        if (!isGroupNameValid) savedStateHandle[GROUP_NAME_KEY] = ""
    }

    fun createConditionCheck(): Boolean {
        groupNameCheck()
        return !uiState.isGroupNameValid || uiState.selectedBook == null
    }

    companion object {
        private const val SELECTED_BOOK_ID_KEY = "selectedBookId"
        private const val CREATE_STEP_KEY = "createStep"
        private const val GROUP_NAME_KEY = "groupName"
        private const val ATTEMPT_ID_KEY = "groupCreate.attemptId"
        private const val BOOK_LIST_METADATA_VIEWED_KEY = "groupCreate.bookListMetadataViewed"
        private const val BOOK_SELECTED_COUNT_KEY = "groupCreate.bookSelectedCount"
        private const val BOOK_CONFIRMED_KEY = "groupCreate.bookConfirmed"

        fun createViewModelFactory(
            groupRepository: GroupRepository,
            bookRepository: BookRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                CreateViewModel(
                    savedStateHandle = createSavedStateHandle(),
                    groupRepository = groupRepository,
                    bookRepository = bookRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                )
            }
        }
    }

    private fun crashContext(operation: CrashOperation) = CrashContext(
        screen = TrackedScreen.GROUP_CREATE,
        operation = operation,
    )
}

sealed class BookState {
    data object Idle : BookState()
    data object Loading : BookState()
    data object Success : BookState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : BookState()
}

sealed class CreateState {
    data object Idle : CreateState()
    data object Loading : CreateState()
    data object Success : CreateState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : CreateState()
}

sealed class SearchState {
    data object Idle : SearchState()
    data object Loading : SearchState()
    data object Success : SearchState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : SearchState()
}
