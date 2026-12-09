package com.yeobaek.core.readerfonts

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSCocoaErrorDomain
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileHandle
import platform.Foundation.NSFileNoSuchFileError
import platform.Foundation.NSFileReadNoSuchFileError
import platform.Foundation.NSPOSIXErrorDomain
import platform.Foundation.NSURL
import platform.Foundation.fileHandleForReadingFromURL
import platform.posix.ENOENT

private fun NSError?.isMissingFile(): Boolean = this != null &&
    when (domain) {
        NSCocoaErrorDomain -> code == NSFileReadNoSuchFileError || code == NSFileNoSuchFileError
        NSPOSIXErrorDomain -> code == ENOENT.toLong()
        else -> false
    }

private fun readFailure(error: NSError?) = ReaderFontException(
    ReaderFontProblem.READ_FAILED,
    error?.let { IllegalStateException("${it.domain} (${it.code})") },
)

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun NSURL.readerFontExists(): Boolean = memScoped {
    val error = alloc<ObjCObjectVar<NSError?>>()
    error.value = null
    if (checkResourceIsReachableAndReturnError(error.ptr)) {
        true
    } else {
        if (!error.value.isMissingFile()) throw readFailure(error.value)
        false
    }
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun NSURL.readReaderFontData(maxBytes: ULong): NSData? = memScoped {
    val error = alloc<ObjCObjectVar<NSError?>>()
    error.value = null
    val handle = NSFileHandle.fileHandleForReadingFromURL(this@readReaderFontData, error.ptr)
    if (handle == null) {
        if (error.value.isMissingFile()) return@memScoped null
        throw readFailure(error.value)
    }
    val data = handle.readAndCloseReaderFontData(maxBytes + 1uL)
    if (data.length == 0uL) throw ReaderFontException(ReaderFontProblem.INVALID_FILE)
    if (data.length > maxBytes) throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
    data
}

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun NSFileHandle.readAndCloseReaderFontData(maxLength: ULong): NSData = memScoped {
    val error = alloc<ObjCObjectVar<NSError?>>()
    error.value = null
    try {
        val data = readDataUpToLength(maxLength, error.ptr)
        if (error.value != null) throw readFailure(error.value)
        data ?: throw readFailure(null)
    } finally {
        error.value = null
        if (!closeAndReturnError(error.ptr)) throw readFailure(error.value)
    }
}
