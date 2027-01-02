package com.yeobaek.core.analytics

internal data class AiCommentShown(
    val clubId: Long,
    val sentenceId: Long,
    val commentId: Long,
    val aiParticipantId: Long,
    val presentation: CommentPresentation,
) : AnalyticsEvent {
    override val name = "ai_comment_shown"
    override val properties = mapOf(
        "club_id" to clubId,
        "sentence_id" to sentenceId,
        "comment_id" to commentId,
        "ai_participant_id" to aiParticipantId,
        "presentation" to presentation.value,
    )
}
