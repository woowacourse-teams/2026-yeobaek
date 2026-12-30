package yeobaek.backend.support.analytics;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

public record AnalyticsEvent(
        String name,
        Map<String, Object> properties
) {

    private static final String MEMBER_CREATE = "backend_member_create";
    private static final String MEMBER_DELETE = "backend_member_delete";
    private static final String BLOCKED_MEMBERS_VIEW = "backend_blocked_members_view";
    private static final String MEMBER_BLOCK = "backend_member_block";
    private static final String MEMBER_UNBLOCK = "backend_member_unblock";
    private static final String BOOKS_VIEW = "backend_books_view";
    private static final String BOOK_VIEW = "backend_book_view";
    private static final String CLUB_CREATE = "backend_club_create";
    private static final String CLUB_JOIN = "backend_club_join";
    private static final String CLUB_LEAVE = "backend_club_leave";
    private static final String CLUBS_VIEW = "backend_clubs_view";
    private static final String CLUB_VIEW = "backend_club_view";
    private static final String PASSAGES_VIEW = "backend_passages_view";
    private static final String PROGRESS_UPDATE = "backend_progress_update";
    private static final String NEW_COMMENT_COUNT_VIEW = "backend_new_comment_count_view";
    private static final String COMMENTED_SENTENCES_VIEW = "backend_commented_sentences_view";
    private static final String COMMENTS_VIEW = "backend_comments_view";
    private static final String COMMENT_CREATE = "backend_comment_create";
    private static final String COMMENT_UPDATE = "backend_comment_update";
    private static final String COMMENT_DELETE = "backend_comment_delete";
    private static final String COMMENT_REPORT = "backend_comment_report";
    private static final String AI_PERSONAS_VIEW = "backend_ai_personas_view";
    private static final String AI_PARTICIPANTS_VIEW = "backend_ai_participants_view";
    private static final String AI_PARTICIPANT_INVITE = "backend_ai_participant_invite";
    private static final String AI_PARTICIPANT_EXPEL = "backend_ai_participant_expel";
    private static final String AI_REPLY_VIEW = "backend_ai_reply_view";
    private static final String AI_COMMENT_PUBLISHED = "backend_ai_comment_published";
    private static final String AI_AUTO_COMMENT_ELIGIBLE = "backend_ai_auto_comment_eligible";

    private static final String CLUB_ID = "club_id";
    private static final String BOOK_ID = "book_id";
    private static final String PASSAGE_ID = "passage_id";
    private static final String SENTENCE_ID = "sentence_id";
    private static final String COMMENT_ID = "comment_id";
    private static final String AI_PARTICIPANT_ID = "ai_participant_id";
    private static final String PERSONA_ID = "persona_id";
    private static final String CURRENT_PASSAGE_ID = "current_passage_id";
    private static final String PROGRESS_RATE = "progress_rate";
    private static final String LAST_READ_PASSAGE_SEQUENCE = "last_read_passage_sequence";
    private static final String API_VARIANT = "api_variant";
    private static final String DEPRECATED_GET = "deprecated_get";
    private static final String EXPLICIT_POST = "explicit_post";

    public AnalyticsEvent {
        properties = Map.copyOf(properties);
    }

    public static AnalyticsEvent memberCreate() {
        return event(MEMBER_CREATE);
    }

    public static AnalyticsEvent memberDelete() {
        return event(MEMBER_DELETE);
    }

    public static AnalyticsEvent blockedMembersView(int blockedMemberCount) {
        return event(BLOCKED_MEMBERS_VIEW, Map.of("blocked_member_count", blockedMemberCount));
    }

    public static AnalyticsEvent memberBlock() {
        return event(MEMBER_BLOCK);
    }

    public static AnalyticsEvent memberUnblock() {
        return event(MEMBER_UNBLOCK);
    }

    public static AnalyticsEvent booksView(boolean searchUsed, int resultCount) {
        return event(BOOKS_VIEW, Map.of(
                "search_used", searchUsed,
                "result_count", resultCount
        ));
    }

    public static AnalyticsEvent bookView(Long bookId, int passageCount, int chapterCount) {
        return event(BOOK_VIEW, Map.of(
                BOOK_ID, bookId,
                "passage_count", passageCount,
                "chapter_count", chapterCount
        ));
    }

    public static AnalyticsEvent clubCreate(Long clubId, Long bookId) {
        return clubAndBookEvent(CLUB_CREATE, clubId, bookId);
    }

    public static AnalyticsEvent clubJoin(Long clubId, Long bookId) {
        return clubAndBookEvent(CLUB_JOIN, clubId, bookId);
    }

    public static AnalyticsEvent clubLeave(Long clubId) {
        return event(CLUB_LEAVE, Map.of(CLUB_ID, clubId));
    }

    public static AnalyticsEvent aiPersonasView(Long clubId, int resultCount) {
        return event(AI_PERSONAS_VIEW, Map.of(CLUB_ID, clubId, "result_count", resultCount));
    }

    public static AnalyticsEvent aiParticipantsView(Long clubId, int resultCount) {
        return event(AI_PARTICIPANTS_VIEW, Map.of(CLUB_ID, clubId, "result_count", resultCount));
    }

    public static AnalyticsEvent aiParticipantInvite(Long clubId, Long personaId, Long participantId) {
        return event(AI_PARTICIPANT_INVITE, Map.of(
                CLUB_ID, clubId,
                "persona_id", personaId,
                AI_PARTICIPANT_ID, participantId
        ));
    }

    public static AnalyticsEvent aiParticipantExpel(Long clubId, Long participantId, boolean deleteComments) {
        return event(AI_PARTICIPANT_EXPEL, Map.of(
                CLUB_ID, clubId,
                AI_PARTICIPANT_ID, participantId,
                "delete_comments", deleteComments
        ));
    }

    public static AnalyticsEvent aiReplyView(Long clubId, Long questionCommentId, Long replyCommentId) {
        return event(AI_REPLY_VIEW, Map.of(
                CLUB_ID, clubId,
                "question_comment_id", questionCommentId,
                "reply_comment_id", replyCommentId
        ));
    }

    public static AnalyticsEvent aiAutoCommentEligible(Long clubId, Long personaId, Long participantId,
                                                        Long jobId, int from, int to, String trigger) {
        return event(AI_AUTO_COMMENT_ELIGIBLE, Map.of(
                CLUB_ID, clubId, PERSONA_ID, personaId, AI_PARTICIPANT_ID, participantId,
                "auto_comment_job_id", jobId, "from_passage_sequence", from, "to_passage_sequence", to,
                "trigger", trigger
        ));
    }

    public static AnalyticsEvent aiAutoCommentPublished(Long clubId, Long sentenceId, Long commentId,
                                                         Long personaId, Long participantId, Long jobId) {
        return event(AI_COMMENT_PUBLISHED, Map.of(
                CLUB_ID, clubId, SENTENCE_ID, sentenceId, COMMENT_ID, commentId,
                PERSONA_ID, personaId, AI_PARTICIPANT_ID, participantId,
                "comment_type", "auto", "auto_comment_job_id", jobId
        ));
    }

    public static AnalyticsEvent aiReplyPublished(Long clubId, Long sentenceId, Long commentId,
                                                   Long personaId, Long participantId, Long questionCommentId) {
        return event(AI_COMMENT_PUBLISHED, Map.of(
                CLUB_ID, clubId, SENTENCE_ID, sentenceId, COMMENT_ID, commentId,
                PERSONA_ID, personaId, AI_PARTICIPANT_ID, participantId,
                "comment_type", "reply", "question_comment_id", questionCommentId
        ));
    }

    public static AnalyticsEvent clubsView(int clubCount) {
        return event(CLUBS_VIEW, Map.of("club_count", clubCount));
    }

    public static AnalyticsEvent clubView(Long clubId, Long bookId, int memberCount,
                                          Integer progressRate, String bookStatus) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(CLUB_ID, clubId);
        properties.put(BOOK_ID, bookId);
        properties.put("member_count", memberCount);
        properties.put("has_progress", progressRate != null);
        if (progressRate != null) {
            properties.put(PROGRESS_RATE, progressRate);
        }
        properties.put("book_status", bookStatus);
        return event(CLUB_VIEW, properties);
    }

    public static AnalyticsEvent passagesView(Long clubId, int from, int to, int passageCount) {
        return event(PASSAGES_VIEW, Map.of(
                CLUB_ID, clubId,
                "from", from,
                "to", to,
                "passage_count", passageCount
        ));
    }

    public static AnalyticsEvent progressUpdate(Long clubId, Long passageId,
                                                int lastReadPassageSequence, int progressRate) {
        return event(PROGRESS_UPDATE, Map.of(
                CLUB_ID, clubId,
                PASSAGE_ID, passageId,
                LAST_READ_PASSAGE_SEQUENCE, lastReadPassageSequence,
                PROGRESS_RATE, progressRate
        ));
    }

    public static AnalyticsEvent newCommentCountView(Long clubId, Long currentPassageId,
                                                     long newCommentCount) {
        return event(NEW_COMMENT_COUNT_VIEW, Map.of(
                CLUB_ID, clubId,
                CURRENT_PASSAGE_ID, currentPassageId,
                "new_comment_count", newCommentCount
        ));
    }

    public static AnalyticsEvent commentedSentencesView(Long clubId, Long currentPassageId,
                                                        int commentedSentenceCount) {
        return commentedSentencesView(CLUB_ID, clubId, currentPassageId, commentedSentenceCount, "ALL", 1);
    }

    public static AnalyticsEvent clubCommentedSentencesViewV2(Long clubId, Long currentPassageId,
                                                              int commentedSentenceCount, String filter) {
        return commentedSentencesView(CLUB_ID, clubId, currentPassageId, commentedSentenceCount, filter, 2);
    }

    public static AnalyticsEvent clubCommentedSentencesViewV3(Long clubId, Long currentPassageId,
                                                              int commentedSentenceCount, String filter) {
        return commentedSentencesView(CLUB_ID, clubId, currentPassageId, commentedSentenceCount, filter, 3);
    }

    public static AnalyticsEvent publicRoomCommentedSentencesViewV2(Long publicRoomId, Long currentPassageId,
                                                                    int commentedSentenceCount, String filter) {
        return commentedSentencesView("public_room_id", publicRoomId, currentPassageId, commentedSentenceCount, filter, 2);
    }

    private static AnalyticsEvent commentedSentencesView(String spaceIdKey, Long spaceId, Long currentPassageId,
                                                         int commentedSentenceCount, String filter, int apiVersion) {
        return event(COMMENTED_SENTENCES_VIEW, Map.of(
                spaceIdKey, spaceId,
                CURRENT_PASSAGE_ID, currentPassageId,
                "commented_sentence_count", commentedSentenceCount,
                "reading_space", CLUB_ID.equals(spaceIdKey) ? "group" : "public_room",
                "api_version", apiVersion,
                "filter", filter.toLowerCase(Locale.ROOT)
        ));
    }

    public static AnalyticsEvent commentsViewFromDeprecatedGet(Long clubId, Long sentenceId, int commentCount) {
        return commentsView(clubId, sentenceId, commentCount, DEPRECATED_GET);
    }

    public static AnalyticsEvent commentsViewFromExplicitPost(Long clubId, Long sentenceId,
                                                              int commentCount) {
        return commentsView(clubId, sentenceId, commentCount, EXPLICIT_POST);
    }

    public static AnalyticsEvent commentCreate(Long clubId, Long sentenceId, Long commentId) {
        return commentCreate(clubId, sentenceId, commentId, null);
    }

    public static AnalyticsEvent commentCreate(Long clubId, Long sentenceId, Long commentId,
                                               Long questionTargetAiParticipantId) {
        Map<String, Object> properties = new LinkedHashMap<>();
        properties.put(CLUB_ID, clubId);
        properties.put(SENTENCE_ID, sentenceId);
        properties.put(COMMENT_ID, commentId);
        properties.put("is_ai_question", questionTargetAiParticipantId != null);
        if (questionTargetAiParticipantId != null) {
            properties.put("question_target_ai_participant_id", questionTargetAiParticipantId);
        }
        return event(COMMENT_CREATE, properties);
    }

    public static AnalyticsEvent commentUpdate(Long commentId) {
        return commentEvent(COMMENT_UPDATE, commentId);
    }

    public static AnalyticsEvent commentDelete(Long commentId) {
        return commentEvent(COMMENT_DELETE, commentId);
    }

    public static AnalyticsEvent commentReport(Long commentId) {
        return commentEvent(COMMENT_REPORT, commentId);
    }

    private static AnalyticsEvent commentsView(Long clubId, Long sentenceId, int commentCount,
                                               String apiVariant) {
        return event(COMMENTS_VIEW, Map.of(
                CLUB_ID, clubId,
                SENTENCE_ID, sentenceId,
                "comment_count", commentCount,
                API_VARIANT, apiVariant
        ));
    }

    private static AnalyticsEvent clubAndBookEvent(String name, Long clubId, Long bookId) {
        return event(name, Map.of(
                CLUB_ID, clubId,
                BOOK_ID, bookId
        ));
    }

    private static AnalyticsEvent commentEvent(String name, Long commentId) {
        return event(name, Map.of(COMMENT_ID, commentId));
    }

    private static AnalyticsEvent event(String name) {
        return event(name, Map.of());
    }

    private static AnalyticsEvent event(String name, Map<String, Object> properties) {
        return new AnalyticsEvent(name, properties);
    }
}
