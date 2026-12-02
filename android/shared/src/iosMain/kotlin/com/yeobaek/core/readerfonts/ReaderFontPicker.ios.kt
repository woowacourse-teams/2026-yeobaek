package com.yeobaek.core.readerfonts

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.uikit.LocalUIViewController
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import platform.Foundation.NSFileHandle
import platform.Foundation.NSURL
import platform.Foundation.closeFile
import platform.Foundation.fileHandleForReadingAtPath
import platform.Foundation.readDataOfLength
import platform.UIKit.UIDocumentPickerDelegateProtocol
import platform.UIKit.UIDocumentPickerViewController
import platform.UniformTypeIdentifiers.UTTypeData
import platform.UniformTypeIdentifiers.UTTypeFont
import platform.darwin.NSObject

@OptIn(ExperimentalForeignApi::class)
@Composable
actual fun rememberPlatformReaderFontPicker(
    onResult: (ReaderFontPickResult) -> Unit,
    operationScope: CoroutineScope?,
): () -> Unit {
    val controller = LocalUIViewController.current
    val compositionScope = rememberCoroutineScope()
    val scope = operationScope ?: compositionScope
    val callback by rememberUpdatedState(onResult)
    val delegate = remember {
        object : NSObject(), UIDocumentPickerDelegateProtocol {
            override fun documentPicker(controller: UIDocumentPickerViewController, didPickDocumentsAtURLs: List<*>) {
                val url = didPickDocumentsAtURLs.firstOrNull() as? NSURL
                if (url == null) {
                    callback(ReaderFontPickResult.Cancelled)
                    return
                }
                scope.launch {
                    val result = withContext(Dispatchers.IO) {
                        val accessed = url.startAccessingSecurityScopedResource()
                        try {
                            val handle = NSFileHandle.fileHandleForReadingAtPath(requireNotNull(url.path))
                                ?: throw ReaderFontException(ReaderFontProblem.READ_FAILED)
                            val bytes = try {
                                val data = handle.readDataOfLength((MAX_READER_FONT_BYTES + 1).toULong())
                                if (data.length >
                                    MAX_READER_FONT_BYTES.toULong()
                                ) {
                                    throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
                                }
                                data.fontBytes()
                            } finally {
                                handle.closeFile()
                            }
                            ReaderFontPickResult.Picked(PickedReaderFont(url.lastPathComponent.orEmpty(), bytes))
                        } catch (cancelled: CancellationException) {
                            throw cancelled
                        } catch (failure: ReaderFontException) {
                            ReaderFontPickResult.Failed(failure.problem)
                        } catch (_: Exception) {
                            ReaderFontPickResult.Failed(ReaderFontProblem.READ_FAILED)
                        } finally {
                            if (accessed) url.stopAccessingSecurityScopedResource()
                        }
                    }
                    callback(result)
                }
            }

            override fun documentPickerWasCancelled(controller: UIDocumentPickerViewController) {
                callback(ReaderFontPickResult.Cancelled)
            }
        }
    }
    val picker =
        remember {
            UIDocumentPickerViewController(forOpeningContentTypes = listOf(UTTypeFont, UTTypeData), asCopy = true)
        }
    DisposableEffect(picker) {
        onDispose { if (picker.presentingViewController != null) picker.dismissViewControllerAnimated(false, null) }
    }
    return {
        picker.delegate = delegate
        picker.allowsMultipleSelection = false
        var presenter = controller
        while (presenter.presentedViewController != null) presenter = requireNotNull(presenter.presentedViewController)
        presenter.presentViewController(picker, animated = true, completion = null)
    }
}
