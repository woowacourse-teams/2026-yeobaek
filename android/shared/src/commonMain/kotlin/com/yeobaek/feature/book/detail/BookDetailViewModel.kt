package com.yeobaek.feature.book.detail

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.yeobaek.core.analytics.BookDetailVisit
import com.yeobaek.core.common.apiError
import com.yeobaek.data.repository.BookRepository
import com.yeobaek.feature.book.detail.model.toUiModel
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.launch

class BookDetailViewModel(
    private val bookId: Long,
    private val bookRepository: BookRepository,
) : ViewModel() {
    val detailVisit = BookDetailVisit()
    var state: BookDetailState by mutableStateOf(BookDetailState.Loading)
        private set

    init {
        loadBookDetail()
    }

    fun retry() {
        if (state is BookDetailState.Loading) return
        loadBookDetail()
    }

    private fun loadBookDetail() {
        state = BookDetailState.Loading
        viewModelScope.launch {
            try {
                val book = bookRepository.getBookDetail(bookId).toUiModel()
                state = BookDetailState.Success(book)
            } catch (exception: CancellationException) {
                throw exception
            } catch (exception: Exception) {
                val error = exception.apiError("책 정보를 불러오지 못했어요. 다시 시도해 주세요.")
                state = BookDetailState.Failure(error.message, error.recovery)
            }
        }
    }

    companion object {
        fun bookDetailViewModelFactory(bookId: Long, bookRepository: BookRepository): ViewModelProvider.Factory =
            viewModelFactory {
                initializer {
                    BookDetailViewModel(bookId = bookId, bookRepository = bookRepository)
                }
            }
    }
}
