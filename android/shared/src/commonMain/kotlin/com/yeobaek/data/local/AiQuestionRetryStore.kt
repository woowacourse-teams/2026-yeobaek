package com.yeobaek.data.local

import com.russhwolf.settings.Settings
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
internal data class PendingAiQuestionRegistration(
    val commentIds: Set<Long>,
    val content: String? = null,
    val targetAiParticipantId: Long? = null,
)

class AiQuestionRetryStore(
    private val settings: Settings,
    memberId: Int,
    clubId: Long,
) {
    private val deletePrefix = "pendingAiQuestionDelete:$memberId:$clubId:"
    private val registrationPrefix = "pendingAiQuestionRegistration:$memberId:$clubId:"

    internal fun pendingDeletes(): Map<Long, Long> = buildMap {
        settings.keys.filter { it.startsWith(deletePrefix) }.forEach { key ->
            val questionId = key.removePrefix(deletePrefix).toLongOrNull()
            val sentenceId = settings.getLongOrNull(key)
            if (questionId != null && sentenceId != null) put(questionId, sentenceId)
        }
    }

    internal fun queueDelete(questionId: Long, sentenceId: Long) {
        settings.putLong("$deletePrefix$questionId", sentenceId)
    }

    internal fun finishDelete(questionId: Long) {
        clearRegistration(questionId)
        settings.remove("$deletePrefix$questionId")
    }

    internal fun pendingRegistration(questionId: Long): PendingAiQuestionRegistration? =
        settings.getStringOrNull("$registrationPrefix$questionId")
            ?.let { saved ->
                if (saved.startsWith('{')) {
                    runCatching { Json.decodeFromString<PendingAiQuestionRegistration>(saved) }.getOrNull()
                } else {
                    PendingAiQuestionRegistration(saved.split(',').mapNotNull(String::toLongOrNull).toSet())
                }
            }

    internal fun recordRegistration(questionId: Long, registration: PendingAiQuestionRegistration) {
        settings.putString("$registrationPrefix$questionId", Json.encodeToString(registration))
    }

    internal fun clearRegistration(questionId: Long) {
        settings.remove("$registrationPrefix$questionId")
    }
}
