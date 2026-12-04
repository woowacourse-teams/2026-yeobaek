package com.yeobaek.feature.onboarding.selectbook

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.analytics.AnalyticsTracker
import com.yeobaek.core.analytics.BookCardContext
import com.yeobaek.core.analytics.BookDetailConfirmed
import com.yeobaek.core.analytics.BookDetailEntryPoint
import com.yeobaek.core.analytics.BookDetailVisit
import com.yeobaek.core.analytics.BookListVisitTracker
import com.yeobaek.core.analytics.BookMetadataSection
import com.yeobaek.core.analytics.BookSearchEntryPoint
import com.yeobaek.core.analytics.BookSearchTracker
import com.yeobaek.core.analytics.EventResult
import com.yeobaek.core.analytics.ReadingOnboardingBookSelected
import com.yeobaek.core.analytics.ReadingOnboardingOption
import com.yeobaek.core.analytics.ReadingOnboardingOptionSelected
import com.yeobaek.core.analytics.ReadingOnboardingPublicRoomJoinSubmitted
import com.yeobaek.core.common.ApiRecovery
import com.yeobaek.core.common.TrackedScreen
import com.yeobaek.core.common.apiError
import com.yeobaek.core.crashlytics.CrashContext
import com.yeobaek.core.crashlytics.CrashLogLevel
import com.yeobaek.core.crashlytics.CrashOperation
import com.yeobaek.core.network.CrashReporter
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.data.repository.PublicRoomRepository
import com.yeobaek.feature.book.detail.BookDetailState
import com.yeobaek.feature.onboarding.selectbook.model.toUiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import com.yeobaek.feature.book.detail.model.toUiModel as toBookDetailUiModel

class OnboardingViewModel(
    private val bookRepository: BookRepository,
    private val publicRoomRepository: PublicRoomRepository,
    private val crashReporter: CrashReporter,
    private val analyticsTracker: AnalyticsTracker,
) : ViewModel() {
    var uiState by mutableStateOf(OnboardingUiState())
        private set
    var currentAttemptId: String? = null
        private set
    val bookListTracker = BookListVisitTracker(BookDetailEntryPoint.ONBOARDING) { analyticsTracker.track(it) }
    var detailVisit = BookDetailVisit()
        private set
    private var initJob: Job? = null
    private var searchJob: Job? = null
    private var bookDetailJob: Job? = null
    val bookSearchTracker = BookSearchTracker(BookSearchEntryPoint.ONBOARDING, { analyticsTracker.track(it) })

    init {
        initList()
    }

    fun initList() {
        if (initJob?.isActive == true) return
        searchJob?.cancel()
        uiState = uiState.copy(
            initBookState = InitBookState.Loading,
            searchState = SearchState.Idle,
        )

        initJob = viewModelScope.launch {
            try {
                val bookList = bookRepository.getBooks()
                crashReporter.track(
                    level = CrashLogLevel.INFO,
                    context = CrashContext(
                        screen = TrackedScreen.ONBOARDING,
                        operation = CrashOperation.ONBOARDING_BOOKS_LOADED,
                        itemCount = bookList.size,
                    ),
                )
                uiState = uiState.copy(
                    bookUiModelList = bookList.map { it.toUiModel() },
                    initBookState = InitBookState.Success,
                )
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = CrashContext(
                        screen = TrackedScreen.ONBOARDING,
                        operation = CrashOperation.ONBOARDING_BOOKS_LOAD_FAILED,
                    ),
                )
                uiState =
                    uiState.copy(
                        initBookState = e.apiError("책 목록을 불러오지 못했어요. 다시 시도해 주세요.").let {
                            InitBookState.Failure(it.message, it.recovery)
                        },
                    )
            }
        }
    }

    fun updateSearchTextValue(newValue: String) {
        if (uiState.initBookState !is InitBookState.Success) return
        if (newValue == uiState.searchTextValue) return
        val searchVersion = bookSearchTracker.queryChanged(newValue.isNotBlank())

        uiState = uiState.copy(
            searchTextValue = newValue,
            searchState = SearchState.Loading,
        )
        searchBooks(newValue, searchVersion)
    }

    fun retryBooks() {
        if (uiState.initBookState is InitBookState.Failure) {
            initList()
        } else if (uiState.searchState is SearchState.Failure) {
            searchBooks(uiState.searchTextValue, bookSearchTracker.queryVersion)
        }
    }

    private fun searchBooks(newValue: String, searchVersion: Long) {
        uiState = uiState.copy(searchState = SearchState.Loading)
        searchJob?.cancel()
        searchJob = viewModelScope.launch {
            try {
                if (newValue.isNotBlank()) delay(300.milliseconds)

                val books = bookRepository.getBooks(newValue)
                currentCoroutineContext().ensureActive()
                uiState = uiState.copy(
                    bookUiModelList = books.map { it.toUiModel() },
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

    fun onSelectBook(id: Long) {
        if (uiState.publicRoomState is PublicRoomState.Loading) return
        val index = uiState.bookUiModelList.indexOfFirst { it.id == id }
        val selectedBook = uiState.bookUiModelList.getOrNull(index) ?: return
        val position = index + 1
        val listVisitId = bookListTracker.selectBook(uiState.bookUiModelList.map { it.id }, position)
        detailVisit = BookDetailVisit()
        uiState.searchResultVersion?.let { version ->
            if (uiState.searchState is SearchState.Success) {
                bookSearchTracker.resultsShown(version, uiState.bookUiModelList.size)
            }
        }
        currentAttemptId = Random.nextLong().toULong().toString(16)
        analyticsTracker.track(
            ReadingOnboardingBookSelected(id, requireNotNull(currentAttemptId)),
            bookSearchTracker.bookSelected() +
                BookCardContext(
                    position = position,
                    genreBadgeShown = selectedBook.genres.any(String::isNotBlank),
                    hashtagsShown = selectedBook.hashtags.any { it.trim().trimStart('#').isNotBlank() },
                    listVisitId = listVisitId,
                ).properties,
        )
        uiState = uiState.copy(
            selectedBookUiState = SelectedBookUiState(selectedBook = selectedBook),
            publicRoomState = PublicRoomState.Idle,
        )
        loadBookDetail(id)
    }

    fun retryBookDetail() {
        val bookId = uiState.selectedBookUiState.selectedBook?.id ?: return
        if (uiState.bookDetailState is BookDetailState.Idle ||
            uiState.bookDetailState is BookDetailState.Loading
        ) {
            return
        }
        loadBookDetail(bookId)
    }

    private fun loadBookDetail(bookId: Long) {
        bookDetailJob?.cancel()
        uiState = uiState.copy(bookDetailState = BookDetailState.Loading)
        bookDetailJob = viewModelScope.launch {
            try {
                val book = bookRepository.getBookDetail(bookId).toBookDetailUiModel()
                currentCoroutineContext().ensureActive()
                if (uiState.selectedBookUiState.selectedBook?.id == bookId) {
                    uiState = uiState.copy(bookDetailState = BookDetailState.Success(book))
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                currentCoroutineContext().ensureActive()
                if (uiState.selectedBookUiState.selectedBook?.id == bookId) {
                    uiState = uiState.copy(
                        bookDetailState = e.apiError("책 정보를 불러오지 못했어요. 다시 시도해 주세요.").let {
                            BookDetailState.Failure(it.message, it.recovery)
                        },
                    )
                }
            }
        }
    }

    fun onMetadataViewed(section: BookMetadataSection) {
        val book = uiState.selectedBookUiState.selectedBook ?: return
        detailVisit.observe(book.id, BookDetailEntryPoint.ONBOARDING.value, section)?.let {
            analyticsTracker.track(it)
        }
    }

    fun showReadingOptions() {
        if (uiState.bookDetailState !is BookDetailState.Success) return
        if (uiState.publicRoomState is PublicRoomState.Loading) return
        if (uiState.selectedBookUiState.isSelected) return
        val bookId = uiState.selectedBookUiState.selectedBook?.id ?: return
        analyticsTracker.track(
            BookDetailConfirmed(bookId, BookDetailEntryPoint.ONBOARDING, currentAttemptId, visit = detailVisit),
        )
        uiState = uiState.copy(
            selectedBookUiState = uiState.selectedBookUiState.copy(isSelected = true),
            publicRoomState = PublicRoomState.Idle,
        )
    }

    fun closeBookDetail() {
        if (uiState.publicRoomState is PublicRoomState.Loading) return
        bookDetailJob?.cancel()
        currentAttemptId = null
        uiState = uiState.copy(
            bookDetailState = BookDetailState.Idle,
            selectedBookUiState = SelectedBookUiState(),
            publicRoomState = PublicRoomState.Idle,
        )
    }

    fun closeBottomSheet() {
        uiState = uiState.copy(
            selectedBookUiState = uiState.selectedBookUiState.copy(
                isSelected = false,
            ),
        )
    }

    fun selectGroupCreate(bookId: Long): String? {
        if (uiState.publicRoomState is PublicRoomState.Loading) return null
        val attemptId = currentAttemptId ?: return null
        analyticsTracker.track(
            ReadingOnboardingOptionSelected(bookId, attemptId, ReadingOnboardingOption.GROUP_CREATE),
        )
        return attemptId
    }

    fun onClickJoinPublicRoom(bookId: Long) {
        if (uiState.publicRoomState is PublicRoomState.Loading) return
        val attemptId = currentAttemptId ?: return
        analyticsTracker.track(
            ReadingOnboardingOptionSelected(bookId, attemptId, ReadingOnboardingOption.PUBLIC_ROOM),
        )
        uiState = uiState.copy(publicRoomState = PublicRoomState.Loading)
        crashReporter.track(
            level = CrashLogLevel.INFO,
            context = publicRoomContext(CrashOperation.ONBOARDING_JOIN_STARTED, bookId),
        )
        viewModelScope.launch {
            var publicRoomId: Long? = null
            try {
                val publicRooms = publicRoomRepository.getPublicRooms()
                    .firstOrNull { selectedBook -> selectedBook.book.bookId == bookId }

                if (publicRooms != null) {
                    publicRoomId = publicRooms.publicRoomId
                    publicRoomRepository.visitPublicRoom(publicRooms.publicRoomId)

                    crashReporter.track(
                        level = CrashLogLevel.INFO,
                        context = publicRoomContext(
                            CrashOperation.ONBOARDING_JOIN_SUCCEEDED,
                            bookId,
                            publicRooms.publicRoomId,
                        ),
                    )

                    analyticsTracker.track(
                        ReadingOnboardingPublicRoomJoinSubmitted(
                            bookId,
                            attemptId,
                            EventResult.SUCCESS,
                            publicRooms.publicRoomId,
                        ),
                    )

                    uiState = uiState.copy(
                        publicRoomState = PublicRoomState.Success,
                    )
                } else {
                    crashReporter.track(
                        level = CrashLogLevel.WARN,
                        context = publicRoomContext(CrashOperation.ONBOARDING_PUBLIC_ROOM_NOT_FOUND, bookId),
                    )
                    analyticsTracker.track(
                        ReadingOnboardingPublicRoomJoinSubmitted(bookId, attemptId, EventResult.FAILURE),
                    )
                    uiState = uiState.copy(
                        publicRoomState = PublicRoomState.Failure("해당 책에 대한 공개방이 없습니다."),
                    )
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                crashReporter.recordException(
                    throwable = e,
                    context = publicRoomContext(CrashOperation.ONBOARDING_JOIN_FAILED, bookId, publicRoomId),
                )
                analyticsTracker.track(
                    ReadingOnboardingPublicRoomJoinSubmitted(bookId, attemptId, EventResult.FAILURE),
                )
                uiState =
                    uiState.copy(
                        publicRoomState = e.apiError("공개방에 참여하지 못했어요. 다시 시도해 주세요.").let {
                            PublicRoomState.Failure(it.message, it.recovery)
                        },
                    )
            }
        }
    }

    fun dismissDialog() {
        uiState = uiState.copy(
            selectedBookUiState = uiState.selectedBookUiState.copy(
                isSelected = false,
            ),
        )
    }

    private fun publicRoomContext(
        operation: CrashOperation,
        bookId: Long,
        publicRoomId: Long? = null,
    ) = CrashContext(
        screen = TrackedScreen.ONBOARDING,
        operation = operation,
        bookId = bookId,
        publicRoomId = publicRoomId,
        readingSpace = "public_room",
    )

    companion object {
        fun onboardingViewModelFactory(
            bookRepository: BookRepository,
            publicRoomRepository: PublicRoomRepository,
            crashReporter: CrashReporter,
            analyticsTracker: AnalyticsTracker,
        ): ViewModelProvider.Factory = viewModelFactory {
            initializer {
                OnboardingViewModel(
                    bookRepository = bookRepository,
                    publicRoomRepository = publicRoomRepository,
                    crashReporter = crashReporter,
                    analyticsTracker = analyticsTracker,
                )
            }
        }
    }
}

sealed class InitBookState {
    data object Idle : InitBookState()
    data object Loading : InitBookState()
    data object Success : InitBookState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : InitBookState()
}

sealed class PublicRoomState {
    data object Idle : PublicRoomState()
    data object Loading : PublicRoomState()
    data object Success : PublicRoomState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : PublicRoomState()
}

sealed class SearchState {
    data object Idle : SearchState()
    data object Loading : SearchState()
    data object Success : SearchState()
    data class Failure(val message: String, val recovery: ApiRecovery = ApiRecovery.RETRY) : SearchState()
}
