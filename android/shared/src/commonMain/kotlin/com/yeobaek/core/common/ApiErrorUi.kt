package com.yeobaek.core.common

import com.yeobaek.core.network.ApiFailureKind
import com.yeobaek.core.network.asApiFailure

enum class ApiRecovery { RETRY, EDIT_INPUT, GO_BACK, CHECK_RESULT }

data class ApiErrorUi(
    val message: String,
    val recovery: ApiRecovery = ApiRecovery.RETRY,
) {
    val canRetry: Boolean get() = recovery == ApiRecovery.RETRY
}

internal fun creationResultUncertainError(): ApiErrorUi =
    ApiErrorUi("처리 결과를 확인하지 못했어요. 목록에서 결과를 확인해 주세요.", ApiRecovery.CHECK_RESULT)

fun Throwable.apiError(
    fallback: String = "요청을 처리하지 못했어요. 잠시 후 다시 시도해 주세요.",
    checkCreationResult: Boolean = false,
    inputRequest: Boolean = false,
): ApiErrorUi {
    val failure = asApiFailure()
    if (checkCreationResult &&
        failure.kind in setOf(
            ApiFailureKind.CONNECTION,
            ApiFailureKind.TIMEOUT,
            ApiFailureKind.SERVER,
            ApiFailureKind.INVALID_RESPONSE,
            ApiFailureKind.UNKNOWN,
        )
    ) {
        return creationResultUncertainError()
    }
    return when (failure.code) {
        "INVALID_REQUEST" -> if (inputRequest) {
            ApiErrorUi("입력한 내용을 확인해 주세요.", ApiRecovery.EDIT_INPUT)
        } else {
            ApiErrorUi("요청을 처리할 수 없어요. 이전 화면에서 다시 확인해 주세요.", ApiRecovery.GO_BACK)
        }

        "DUPLICATE_NICKNAME" -> ApiErrorUi("이미 사용 중인 닉네임이에요. 다른 닉네임을 입력해 주세요.", ApiRecovery.EDIT_INPUT)

        "JOIN_CODE_NOT_FOUND" -> ApiErrorUi("초대 코드에 해당하는 모임이 없어요. 코드를 다시 확인해 주세요.", ApiRecovery.EDIT_INPUT)

        "NOT_CLUB_MEMBER" -> ApiErrorUi("참여한 모임에서만 이용할 수 있어요. 모임 목록을 확인해 주세요.", ApiRecovery.GO_BACK)

        "NOT_COMMENT_OWNER" -> ApiErrorUi("내가 작성한 댓글만 수정하거나 삭제할 수 있어요.", ApiRecovery.GO_BACK)

        "CANNOT_REPORT_OWN_COMMENT" -> ApiErrorUi("내가 작성한 댓글은 신고할 수 없어요.", ApiRecovery.GO_BACK)

        "CANNOT_BLOCK_SELF" -> ApiErrorUi("자신을 차단할 수 없어요.", ApiRecovery.GO_BACK)

        "BOOK_NOT_AVAILABLE" -> ApiErrorUi("현재 읽을 수 없는 책이에요. 다른 책을 선택해 주세요.", ApiRecovery.GO_BACK)

        "MEMBER_NOT_FOUND", "UNAUTHORIZED" -> ApiErrorUi("회원 정보를 확인할 수 없어요. 이전 화면으로 돌아가 주세요.", ApiRecovery.GO_BACK)

        "BOOK_NOT_FOUND", "CLUB_NOT_FOUND", "PUBLIC_ROOM_NOT_FOUND", "PASSAGE_NOT_FOUND", "SENTENCE_NOT_FOUND",
        "COMMENT_NOT_FOUND", "SENTENCE_NOT_IN_CLUB_BOOK",
        ->
            ApiErrorUi("대상이 삭제되었거나 더 이상 이용할 수 없어요. 이전 화면에서 다시 확인해 주세요.", ApiRecovery.GO_BACK)

        else -> when {
            failure.statusCode == 429 -> ApiErrorUi("요청이 많아요. 잠시 후 다시 시도해 주세요.")

            failure.statusCode == 401 || failure.statusCode == 403 ->
                ApiErrorUi("이 요청을 처리할 권한이 없어요. 이전 화면에서 다시 확인해 주세요.", ApiRecovery.GO_BACK)

            failure.kind == ApiFailureKind.CONNECTION -> ApiErrorUi("인터넷 연결을 확인한 뒤 다시 시도해 주세요.")

            failure.kind == ApiFailureKind.TIMEOUT -> ApiErrorUi("응답이 늦어지고 있어요. 잠시 후 다시 시도해 주세요.")

            failure.kind == ApiFailureKind.SERVER -> ApiErrorUi("서버에 일시적인 문제가 있어요. 잠시 후 다시 시도해 주세요.")

            failure.kind == ApiFailureKind.REJECTED -> ApiErrorUi(fallback, ApiRecovery.GO_BACK)

            else -> ApiErrorUi(fallback)
        }
    }
}
