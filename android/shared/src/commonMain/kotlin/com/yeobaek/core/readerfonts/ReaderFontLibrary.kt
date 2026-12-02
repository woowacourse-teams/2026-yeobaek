package com.yeobaek.core.readerfonts

import androidx.compose.ui.text.font.FontFamily
import com.russhwolf.settings.Settings
import com.yeobaek.core.readersettings.ReaderFont
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

@Serializable
data class AddedReaderFontInfo(val id: String, val name: String, val fileName: String) {
    init {
        ReaderFont.Added(id)
    }
    val choice: ReaderFont.Added get() = ReaderFont.Added(id)
}

data class ReaderFontLibraryState(
    val loaded: Boolean = false,
    val fonts: List<AddedReaderFontInfo> = emptyList(),
    val families: Map<String, FontFamily> = emptyMap(),
)

class ReaderFontCandidate internal constructor(
    val info: AddedReaderFontInfo,
    val family: FontFamily,
    internal val bytes: ByteArray,
)

class ReaderFontLibrary(private val files: ReaderFontFiles, private val settings: Settings) {
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(ReaderFontLibraryState())
    val state = mutableState.asStateFlow()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun initialize() = withContext(Dispatchers.IO) {
        mutex.withLock {
            if (mutableState.value.loaded) return@withLock
            val fonts = try {
                settings.getStringOrNull(INDEX)?.let { json.decodeFromString<List<AddedReaderFontInfo>>(it) }.orEmpty()
            } catch (_: SerializationException) {
                emptyList()
            } catch (_: IllegalArgumentException) {
                emptyList()
            }
            mutableState.value =
                ReaderFontLibraryState(loaded = true, fonts = fonts.distinctBy { it.id }.filter { files.exists(it.id) })
        }
    }

    suspend fun family(font: ReaderFont.Added): FontFamily? {
        initialize()
        return withContext(Dispatchers.IO) {
            mutex.withLock {
                mutableState.value.families[font.id]?.let { return@withLock it }
                if (mutableState.value.fonts.none { it.id == font.id }) return@withLock null
                val bytes = files.read(font.id) ?: return@withLock null
                if (bytes.size > MAX_READER_FONT_BYTES || files.sha256(bytes) != font.id) return@withLock null
                val family = files.loadFamily(font.id, bytes) ?: return@withLock null
                mutableState.value =
                    mutableState.value.copy(families = mutableState.value.families + (font.id to family))
                family
            }
        }
    }

    suspend fun prepare(file: PickedReaderFont): ReaderFontCandidate {
        initialize()
        return withContext(Dispatchers.IO) {
            if (file.bytes.size > MAX_READER_FONT_BYTES) throw ReaderFontException(ReaderFontProblem.TOO_LARGE)
            val bytes = file.bytes.copyOf()
            val name = readerFontDisplayName(PickedReaderFont(file.fileName, bytes))
            val id = files.sha256(bytes)
            val info = mutableState.value.fonts.firstOrNull { it.id == id }
                ?: AddedReaderFontInfo(id, name, file.fileName.filterNot { it.isISOControl() }.take(255))
            val family = mutableState.value.families[id] ?: files.loadFamily(id, bytes)
                ?: throw ReaderFontException(ReaderFontProblem.INVALID_FILE)
            ReaderFontCandidate(info, family, bytes)
        }
    }

    suspend fun add(candidate: ReaderFontCandidate): AddedReaderFontInfo {
        initialize()
        return withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                val previous = mutableState.value
                previous.fonts.firstOrNull { it.id == candidate.info.id }?.let {
                    mutableState.value = previous.copy(families = previous.families + (it.id to candidate.family))
                    return@withLock it
                }
                try {
                    files.write(candidate.info.id, candidate.bytes)
                    settings.putString(INDEX, json.encodeToString(previous.fonts + candidate.info))
                } catch (failure: Exception) {
                    try {
                        files.delete(candidate.info.id)
                    } catch (cleanup: Exception) {
                        failure.addSuppressed(cleanup)
                    }
                    throw ReaderFontException(ReaderFontProblem.SAVE_FAILED, failure)
                }
                mutableState.value = previous.copy(
                    fonts = previous.fonts + candidate.info,
                    families = previous.families + (candidate.info.id to candidate.family),
                )
                candidate.info
            }
        }
    }

    suspend fun remove(font: ReaderFont.Added) {
        initialize()
        withContext(NonCancellable + Dispatchers.IO) {
            mutex.withLock {
                val previous = mutableState.value
                if (previous.fonts.none { it.id == font.id }) return@withLock
                val remaining = previous.fonts.filterNot { it.id == font.id }
                try {
                    settings.putString(INDEX, json.encodeToString(remaining))
                    files.delete(font.id)
                } catch (failure: Exception) {
                    try {
                        settings.putString(INDEX, json.encodeToString(previous.fonts))
                    } catch (rollback: Exception) {
                        failure.addSuppressed(rollback)
                    }
                    throw ReaderFontException(ReaderFontProblem.DELETE_FAILED, failure)
                }
                mutableState.value = previous.copy(fonts = remaining, families = previous.families - font.id)
            }
        }
    }

    suspend fun familyOrNull(font: ReaderFont.Added): FontFamily? = try {
        family(font)
    } catch (cancelled: CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        null
    }

    companion object {
        private const val INDEX = "readerAddedFonts"
    }
}
