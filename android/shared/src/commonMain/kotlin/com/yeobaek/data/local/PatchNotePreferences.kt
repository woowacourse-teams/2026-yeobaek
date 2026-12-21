package com.yeobaek.data.local

import com.russhwolf.settings.Settings
import com.yeobaek.core.config.PatchNote
import com.yeobaek.core.config.decodePatchNote
import com.yeobaek.core.update.UpdatePolicyPlatform
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json

class PatchNotePreferences(private val settings: Settings) {
    private val cachedPatchNote = MutableStateFlow(settings.getStringOrNull(CACHED_PATCH_NOTE))
    private val mutableAcknowledgedIds = MutableStateFlow(readAcknowledgedIds())
    val acknowledgedIds = mutableAcknowledgedIds.asStateFlow()

    fun observeFor(platform: UpdatePolicyPlatform, appVersion: String): Flow<PatchNote?> =
        cachedPatchNote.map { raw -> raw?.let { decodePatchNote(it, platform, appVersion) } }

    fun save(raw: String) {
        settings.putString(CACHED_PATCH_NOTE, raw)
        cachedPatchNote.value = raw
    }

    fun acknowledge(id: String) {
        val ids = mutableAcknowledgedIds.value
        if (id in ids) return
        val updated = ids + id
        settings.putString(ACKNOWLEDGED_PATCH_NOTES, Json.encodeToString(updated))
        mutableAcknowledgedIds.value = updated
    }

    private fun readAcknowledgedIds(): Set<String> {
        val raw = settings.getStringOrNull(ACKNOWLEDGED_PATCH_NOTES) ?: return emptySet()
        return try {
            Json.decodeFromString<Set<String>>(raw)
        } catch (_: SerializationException) {
            emptySet()
        }
    }

    private companion object {
        const val CACHED_PATCH_NOTE = "nextPatchNote"
        const val ACKNOWLEDGED_PATCH_NOTES = "acknowledgedPatchNotes"
    }
}
