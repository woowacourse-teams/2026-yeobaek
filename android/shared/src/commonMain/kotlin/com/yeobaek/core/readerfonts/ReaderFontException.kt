package com.yeobaek.core.readerfonts

enum class ReaderFontProblem { INVALID_FILE, TOO_LARGE, READ_FAILED, SAVE_FAILED, DELETE_FAILED }

class ReaderFontException(val problem: ReaderFontProblem, cause: Throwable? = null) : Exception(problem.name, cause)
