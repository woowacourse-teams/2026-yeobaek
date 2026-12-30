package com.yeobaek.data.local

import com.russhwolf.settings.Settings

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

    internal fun commentIdsBeforeRegistration(questionId: Long): Set<Long>? =
        settings.getStringOrNull("$registrationPrefix$questionId")
            ?.split(',')
            ?.mapNotNull(String::toLongOrNull)
            ?.toSet()

    internal fun recordRegistration(questionId: Long, commentIds: Set<Long>) {
        settings.putString("$registrationPrefix$questionId", commentIds.joinToString(","))
    }

    internal fun clearRegistration(questionId: Long) {
        settings.remove("$registrationPrefix$questionId")
    }
}
