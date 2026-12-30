package com.yeobaek.data.model

sealed interface AiReplyLookupResult {
    data class Published(val reply: CommentModel) : AiReplyLookupResult
    data class Finished(val status: AiReplyStatus) : AiReplyLookupResult
    data object NoReplyYet : AiReplyLookupResult
}
