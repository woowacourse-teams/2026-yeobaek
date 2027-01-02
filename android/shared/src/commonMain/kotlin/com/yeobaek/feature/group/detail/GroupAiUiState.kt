package com.yeobaek.feature.group.detail

import com.yeobaek.data.model.AiParticipantModel
import com.yeobaek.data.model.InvitableAiPersona

data class AiInviteUiState(
    val personas: List<InvitableAiPersona> = emptyList(),
    val query: String = "",
    val selectedIds: Set<Long> = emptySet(),
    val isLoading: Boolean = true,
    val isSubmitting: Boolean = false,
    val loadError: String? = null,
    val submitError: String? = null,
) {
    val visiblePersonas: List<InvitableAiPersona>
        get() = personas.filter { it.name.contains(query.trim(), ignoreCase = true) }

    val canSubmit: Boolean
        get() = !isLoading && !isSubmitting && selectedIds.isNotEmpty()
}

data class AiExpulsionUiState(
    val participant: AiParticipantModel,
    val deleteComments: Boolean = false,
    val isSubmitting: Boolean = false,
    val error: String? = null,
)

sealed interface GroupAiAction {
    data object OpenInvite : GroupAiAction
    data object CloseInvite : GroupAiAction
    data object RetryInvitable : GroupAiAction
    data class Search(val query: String) : GroupAiAction
    data class ToggleSelection(val personaId: Long) : GroupAiAction
    data object SubmitInvite : GroupAiAction
    data class OpenExpulsion(val aiParticipantId: Long) : GroupAiAction
    data class SetDeleteComments(val deleteComments: Boolean) : GroupAiAction
    data object CloseExpulsion : GroupAiAction
    data object ConfirmExpulsion : GroupAiAction
    data object ConsumeFeedback : GroupAiAction
}

internal fun String.withObjectParticle(): String {
    val finalSyllable = lastOrNull()
    val hasFinalConsonant = finalSyllable != null &&
        finalSyllable in '가'..'힣' &&
        (finalSyllable - '가') % 28 != 0
    return this + if (hasFinalConsonant) "을" else "를"
}
