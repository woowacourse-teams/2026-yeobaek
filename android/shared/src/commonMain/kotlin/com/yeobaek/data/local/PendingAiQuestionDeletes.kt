package com.yeobaek.data.local

import com.russhwolf.settings.Settings

class PendingAiQuestionDeletes(
    private val settings: Settings,
    memberId: Int,
    clubId: Long,
) {
    private val prefix = "pendingAiQuestionDelete:$memberId:$clubId:"

    internal fun load(): Map<Long, Long> = buildMap {
        settings.keys.filter { it.startsWith(prefix) }.forEach { key ->
            val questionId = key.removePrefix(prefix).toLongOrNull()
            val sentenceId = settings.getLongOrNull(key)
            if (questionId != null && sentenceId != null) put(questionId, sentenceId)
        }
    }

    internal fun add(questionId: Long, sentenceId: Long) {
        settings.putLong("$prefix$questionId", sentenceId)
    }

    internal fun remove(questionId: Long) {
        settings.remove("$prefix$questionId")
    }
}
