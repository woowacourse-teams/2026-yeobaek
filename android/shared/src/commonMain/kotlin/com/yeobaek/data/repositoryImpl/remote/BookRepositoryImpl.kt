package com.yeobaek.data.repositoryImpl.remote

import com.yeobaek.core.network.ApiException
import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.requestApiBody
import com.yeobaek.data.api.BookApi
import com.yeobaek.data.dto.toModel
import com.yeobaek.data.model.BookDetailModel
import com.yeobaek.data.model.BookModel
import com.yeobaek.data.repository.BookRepository

class BookRepositoryImpl(
    private val bookApi: BookApi,
) : BookRepository {
    override suspend fun getBooks(keyword: String): List<BookModel> =
        requestApiBody { bookApi.getBooks(keyword) }.toModel()

    override suspend fun getBook(bookId: Long): BookModel = getBooks().find { it.id == bookId }
        ?: throw ApiException(ApiFailureKind.REJECTED, code = "BOOK_NOT_FOUND")

    override suspend fun getBookDetail(bookId: Long): BookDetailModel =
        requestApiBody { bookApi.getBookDetail(bookId = bookId) }.toModel()
}
