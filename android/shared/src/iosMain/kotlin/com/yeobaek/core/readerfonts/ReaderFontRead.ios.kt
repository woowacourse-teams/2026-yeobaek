package com.yeobaek.core.readerfonts

import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.ObjCObjectVar
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.value
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSFileHandle

@OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)
internal fun NSFileHandle.readAndCloseReaderFontData(maxLength: ULong): NSData? = memScoped {
    val readError = alloc<ObjCObjectVar<NSError?>>()
    readError.value = null
    val closeError = alloc<ObjCObjectVar<NSError?>>()
    closeError.value = null
    var closedSuccessfully = false
    val data = try {
        readDataUpToLength(maxLength, readError.ptr)
    } finally {
        closedSuccessfully = closeAndReturnError(closeError.ptr)
    }
    if (readError.value != null || closeError.value != null || !closedSuccessfully) null else data
}
