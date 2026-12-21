package yeobaek.backend.comment.service;

import static yeobaek.backend.support.LogField.CLUB_ID;
import static yeobaek.backend.support.LogField.COMMENT_ID;
import static yeobaek.backend.support.LogField.CURRENT_PASSAGE_ID;
import static yeobaek.backend.support.LogField.MEMBER_ID;
import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SENTENCE_ID;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.time.ZoneId;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiReplyJob;
import yeobaek.backend.ai.domain.AiReplyJob.Status;
import yeobaek.backend.ai.repository.AiReplyJobRepository;
import yeobaek.backend.ai.repository.AiReplyLookup;
import yeobaek.backend.ai.service.AiParticipantService;
import yeobaek.backend.ai.service.AiProfileImageUrlResolver;
import yeobaek.backend.ai.service.AiReplyJobs;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.CommentLike;
import yeobaek.backend.comment.domain.CommentReport;
import yeobaek.backend.comment.domain.CommentView;
import yeobaek.backend.comment.domain.CommentedSentence;
import yeobaek.backend.comment.domain.CommentedSentenceFilter;
import yeobaek.backend.comment.domain.CommentedSentences;
import yeobaek.backend.comment.domain.Comments;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.dto.CommentLikeResponse;
import yeobaek.backend.comment.dto.CommentResponse;
import yeobaek.backend.comment.dto.CommentResponseV2;
import yeobaek.backend.comment.dto.CommentResponseV2.AiReplyStatus;
import yeobaek.backend.comment.dto.CommentedSentenceResponse;
import yeobaek.backend.comment.dto.CommentedSentencesResponse;
import yeobaek.backend.comment.dto.CommentsResponse;
import yeobaek.backend.comment.dto.CommentsResponseV2;
import yeobaek.backend.comment.dto.NewCommentCountResponse;
import yeobaek.backend.comment.event.ClubSentenceCommentCreatedEvent;
import yeobaek.backend.comment.event.PublicRoomSentenceCommentCreatedEvent;
import yeobaek.backend.comment.repository.CommentLikeRepository;
import yeobaek.backend.comment.repository.CommentLikeSummary;
import yeobaek.backend.comment.repository.CommentReportRepository;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.repository.CommentSentenceRow;
import yeobaek.backend.comment.repository.CommentViewRepository;
import yeobaek.backend.member.repository.MemberBlockRepository;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.ForbiddenException;
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
@Slf4j
public class CommentService {

    private static final String AI_QUESTION = "aiQuestion";

    private final CommentRepository commentRepository;
    private final CommentLikeRepository commentLikeRepository;
    private final CommentReportRepository commentReportRepository;
    private final CommentViewRepository commentViewRepository;
    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final SentenceRepository sentenceRepository;
    private final PassageRepository passageRepository;
    private final MemberRepository memberRepository;
    private final MemberBlockRepository memberBlockRepository;
    private final PublicRoomRepository publicRoomRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final AiParticipantService aiParticipantService;
    private final AiProfileImageUrlResolver aiProfileImageUrlResolver;
    private final AiReplyJobs aiReplyJobs;
    private final AiReplyJobRepository aiReplyJobRepository;

    @Transactional
    public CommentsResponse findComments(Long memberId, Long clubId, Long sentenceId) {
        List<Comment> comments = loadComments(memberId, clubId, sentenceId, false);
        Map<Long, CommentLikeSummary> likes = loadLikes(memberId, comments);
        var response = new CommentsResponse(comments.stream()
                .map(comment -> toResponse(comment, memberId, likes.get(comment.getId())))
                .toList());
        recordCommentsView(memberId, clubId, sentenceId, comments);
        return response;
    }

    @Transactional
    public CommentsResponseV2 findCommentsV2(Long memberId, Long clubId, Long sentenceId) {
        List<Comment> comments = loadComments(memberId, clubId, sentenceId, true);
        Map<Long, CommentLikeSummary> likes = loadLikes(memberId, comments);
        Map<Long, AiReplyStatus> replyStatuses = loadAiReplyStatuses(comments);
        var response = new CommentsResponseV2(comments.stream()
                .map(comment -> toResponseV2(comment, memberId, likes.get(comment.getId()),
                        replyStatuses.get(comment.getId())))
                .toList());
        recordCommentsView(memberId, clubId, sentenceId, comments);
        return response;
    }

    private Map<Long, AiReplyStatus> loadAiReplyStatuses(List<Comment> comments) {
        List<Long> questionIds = comments.stream()
                .filter(comment -> comment.getQuestionTargetAiParticipant() != null)
                .map(Comment::getId)
                .toList();
        if (questionIds.isEmpty()) {
            return Map.of();
        }

        return aiReplyJobRepository.findAllByQuestionCommentIdIn(questionIds).stream()
                .collect(Collectors.toMap(AiReplyJob::getQuestionCommentId, AiReplyStatus::from));
    }

    private List<Comment> loadComments(Long memberId, Long clubId, Long sentenceId, boolean includeAi) {
        log.atInfo().addKeyValue(OPERATION, "comment.findComments")
                .addKeyValue(CLUB_ID, clubId).addKeyValue(SENTENCE_ID, sentenceId)
                .log("댓글 목록을 조회합니다.");
        validateSentenceContext(memberId, clubId, sentenceId);
        List<Comment> comments = includeAi
                ? commentRepository.findVisibleCommentsByClubIdAndSentenceIdWithAi(memberId, clubId, sentenceId)
                : commentRepository.findVisibleCommentsByClubIdAndSentenceId(memberId, clubId, sentenceId);
        return comments;
    }

    private void recordCommentsView(Long memberId, Long clubId, Long sentenceId, List<Comment> comments) {
        markAsViewed(memberId, comments.stream().map(Comment::getId).toList());
        log.atInfo().addKeyValue(OPERATION, "comment.findComments").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(SENTENCE_ID, sentenceId)
                .addKeyValue("resultCount", comments.size()).log("댓글 목록을 조회했습니다.");
    }

    private Map<Long, CommentLikeSummary> loadLikes(Long memberId, List<Comment> comments) {
        if (comments.isEmpty()) {
            return Map.of();
        }
        return commentLikeRepository.findSummariesByCommentIds(memberId, comments.stream().map(Comment::getId).toList())
                .stream().collect(Collectors.toMap(CommentLikeSummary::commentId, Function.identity()));
    }

    private CommentResponse toResponse(Comment comment, Long memberId, CommentLikeSummary summary) {
        return CommentResponse.of(comment, memberId, summary == null ? 0 : summary.likeCount(),
                summary != null && summary.likedByMe());
    }

    @Transactional
    public CommentResponse create(Long memberId, Long clubId, Long sentenceId, CommentContent content) {
        return CommentResponse.withoutLike(createComment(memberId, clubId, sentenceId, content, null), memberId);
    }

    @Transactional
    public CommentResponseV2 createV2(Long memberId, Long clubId, Long sentenceId, CommentContent content,
                                  Long questionTargetAiParticipantId) {
        Comment comment = createComment(memberId, clubId, sentenceId, content, questionTargetAiParticipantId);
        AiReplyStatus replyStatus = questionTargetAiParticipantId == null ? null : AiReplyStatus.PENDING;
        return CommentResponseV2.of(comment, memberId, 0, false, replyStatus);
    }

    private Comment createComment(Long memberId, Long clubId, Long sentenceId, CommentContent content,
                                  Long questionTargetAiParticipantId) {
        log.atInfo().addKeyValue(OPERATION, "comment.create")
                .addKeyValue(CLUB_ID, clubId).addKeyValue(SENTENCE_ID, sentenceId)
                .addKeyValue(AI_QUESTION, questionTargetAiParticipantId != null)
                .log("댓글을 작성합니다.");

        SentenceContext context = validateSentenceContext(memberId, clubId, sentenceId);
        AiParticipant target = questionTargetAiParticipantId == null ? null
                : aiParticipantService.getClubParticipantForUpdate(clubId, questionTargetAiParticipantId);

        Comment comment = target == null
                ? new Comment(context.clubMember(), context.sentence(), content)
                : Comment.question(context.clubMember(), context.sentence(), content, target);

        comment = commentRepository.save(comment);
        if (target != null) {
            aiReplyJobs.enqueue(clubId, comment.getId(), memberId, target.getId());
        }

        commentViewRepository.save(new CommentView(memberRepository.getReferenceById(memberId), comment));
        eventPublisher.publishEvent(new ClubSentenceCommentCreatedEvent(comment.getId(), clubId, sentenceId, memberId,
                context.sentence().getPassage().getSequence().value(),
                comment.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant()));

        var completed = log.atInfo().addKeyValue(OPERATION, "comment.create").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(SENTENCE_ID, sentenceId)
                .addKeyValue(COMMENT_ID, comment.getId()).addKeyValue(AI_QUESTION, target != null);
        if (target != null) {
            completed = completed.addKeyValue("aiParticipantId", target.getId());
        }
        completed.log("댓글을 작성했습니다.");
        return comment;
    }

    @Transactional
    public Comment publishAiReply(Comment question, AiParticipant participant, CommentContent answer) {
        return commentRepository.save(Comment.aiReply(question, participant, answer));
    }

    @Transactional
    public Comment publishAiAutoComment(Sentence sentence, AiParticipant participant, CommentContent content) {
        return commentRepository.save(Comment.aiAutoComment(sentence, participant, content));
    }

    @Transactional
    public Optional<CommentResponseV2> findAiReply(Long memberId, Long clubId, Long questionCommentId) {
        ClubMember clubMember = clubMemberRepository.findJoinedByMemberIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new BadRequestException(
                        ErrorCode.NOT_CLUB_MEMBER, "모임 구성원만 AI 답변을 조회할 수 있습니다."));

        AiReplyLookup state = aiReplyJobRepository.findReply(clubId, questionCommentId, memberId)
                .orElseThrow(() -> new BadRequestException(
                        ErrorCode.AI_REPLY_JOB_NOT_FOUND, "이 질문에 대한 AI 답변 작업이 없습니다."));

        clubMember.ensureBookAvailable();
        Status status = state.existingQuestionId() == null ? Status.CANCELLED : state.status();
        return switch (status) {
            case PENDING, PROCESSING -> Optional.empty();
            case FAILED -> throw new BadRequestException(ErrorCode.AI_REPLY_FAILED, "AI 답변을 생성하지 못했습니다.");
            case REJECTED -> throw new BadRequestException(ErrorCode.AI_REPLY_REJECTED, "AI가 이 질문에 대한 답변을 거절했습니다.");
            case CANCELLED -> throw new BadRequestException(ErrorCode.AI_REPLY_CANCELLED, "AI 답변 생성이 취소되었습니다.");
            case SUCCEEDED -> Optional.of(findPublishedAiReply(state.replyCommentId(), memberId));
        };
    }

    private CommentResponseV2 findPublishedAiReply(Long commentId, Long memberId) {
        return Optional.ofNullable(commentId)
                .flatMap(commentRepository::findById)
                .map(comment -> viewAiReply(comment, memberId))
                .orElseThrow(() -> new BadRequestException(ErrorCode.AI_REPLY_CANCELLED, "AI 답변이 삭제되었습니다."));
    }

    private CommentResponseV2 viewAiReply(Comment comment, Long requesterId) {
        commentRepository.findByIdForUpdate(comment.getId())
                .orElseThrow(() -> new NotFoundException(ErrorCode.COMMENT_NOT_FOUND,
                        "댓글이 존재하지 않습니다: commentId=" + comment.getId()));
        markAsViewed(requesterId, List.of(comment.getId()));
        CommentLikeSummary summary = commentLikeRepository.findSummaryByCommentId(requesterId, comment.getId())
                .orElse(null);
        return toResponseV2(comment, requesterId, summary, null);
    }

    private CommentResponseV2 toResponseV2(Comment comment, Long memberId, CommentLikeSummary summary,
                                           AiReplyStatus replyStatus) {
        CommentResponseV2 response = CommentResponseV2.of(comment, memberId, summary == null ? 0 : summary.likeCount(),
                summary != null && summary.likedByMe(), replyStatus);
        if (response.profileImageUrl() == null) {
            return response;
        }
        return response.withProfileImageUrl(aiProfileImageUrlResolver.resolve(response.profileImageUrl()));
    }

    @Transactional
    public CommentsResponse findPublicRoomComments(Long memberId, Long publicRoomId, Long sentenceId) {
        PublicRoom room = validatePublicRoomSentenceContext(publicRoomId, sentenceId).room();
        var response = new CommentsResponse(commentRepository.findVisibleResponsesInPublicRoom(
                memberId, room.getId(), sentenceId));
        markAsViewed(memberId, response.comments().stream().map(CommentResponse::commentId).toList());
        return response;
    }

    @Transactional
    public CommentResponse createInPublicRoom(Long memberId, Long publicRoomId, Long sentenceId,
                                              CommentContent content) {
        PublicRoomSentenceContext context = validatePublicRoomSentenceContext(publicRoomId, sentenceId);
        Comment comment = commentRepository.save(new Comment(context.room(),
                memberRepository.getReferenceById(memberId), context.sentence(), content));
        commentViewRepository.save(new CommentView(memberRepository.getReferenceById(memberId), comment));

        eventPublisher.publishEvent(new PublicRoomSentenceCommentCreatedEvent(
                comment.getId(), publicRoomId, sentenceId, memberId,
                context.sentence().getPassage().getSequence().value(),
                comment.getCreatedAt().atZone(ZoneId.systemDefault()).toInstant()));
        return CommentResponse.withoutLike(comment, memberId);
    }

    @Transactional(readOnly = true)
    public NewCommentCountResponse countNewPublicRoomComments(Long memberId, Long publicRoomId,
                                                              Long currentPassageId) {
        PublicRoom room = findPublicRoom(publicRoomId);
        Passage passage = findPassage(currentPassageId);
        room.ensureCanRead(passage);
        long count = commentRepository.countNewVisibleCommentsInPublicRoom(
                memberId, publicRoomId, passage.getSequence().value());
        return new NewCommentCountResponse(count);
    }

    @Transactional(readOnly = true)
    public CommentedSentencesResponse findPublicRoomCommentedSentences(Long memberId, Long publicRoomId,
                                                                       Long currentPassageId) {
        PublicRoom room = findPublicRoom(publicRoomId);
        Passage currentPassage = findPassage(currentPassageId);

        room.ensureCanRead(currentPassage);

        return new CommentedSentencesResponse(loadPublicRoomCommentedSentences(memberId, publicRoomId).values().stream()
                .map(sentence -> toResponse(sentence, currentPassage))
                .sorted(commentedSentenceComparator())
                .toList());
    }

    @Transactional(readOnly = true)
    public CommentedSentencesResponse findPublicRoomCommentedSentencesV2(
            Long memberId,
            Long publicRoomId,
            Long currentPassageId,
            CommentedSentenceFilter filter
    ) {
        log.atInfo().addKeyValue(OPERATION, "comment.findPublicRoomCommentedSentencesV2")
                .addKeyValue("publicRoomId", publicRoomId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .addKeyValue("filter", filter).log("공개방 댓글 문장 목록 v2를 조회합니다.");

        PublicRoom room = findPublicRoom(publicRoomId);
        Passage currentPassage = findPassage(currentPassageId);

        room.ensureCanRead(currentPassage);

        CommentedSentences sentences = loadPublicRoomCommentedSentences(memberId, publicRoomId);
        CommentedSentences selected = switch (filter) {
            case ALL -> sentences;
            case NEW -> sentences.withUnreadCommentsUpTo(currentPassage);
        };
        CommentedSentencesResponse response = toResponse(selected.sortedByPositionInBook(), currentPassage);

        log.atInfo().addKeyValue(OPERATION, "comment.findPublicRoomCommentedSentencesV2")
                .addKeyValue(RESULT, SUCCESS).addKeyValue("publicRoomId", publicRoomId)
                .addKeyValue(CURRENT_PASSAGE_ID, currentPassageId).addKeyValue("filter", filter)
                .addKeyValue("resultCount", response.commentedSentences().size())
                .log("공개방 댓글 문장 목록 v2를 조회했습니다.");
        return response;
    }

    private CommentedSentences loadPublicRoomCommentedSentences(Long memberId, Long publicRoomId) {
        Comments comments = new Comments(commentRepository.findAllWithSentenceByPublicRoomId(publicRoomId));
        Set<Long> blockedMemberIds = new HashSet<>(memberBlockRepository.findBlockedMemberIdsByBlockerId(memberId));

        Comments visibleComments = comments.excludingWrittenBy(blockedMemberIds);

        Set<Long> viewedCommentIds = visibleComments.isEmpty()
                ? Set.of()
                : new HashSet<>(commentViewRepository.findViewedCommentIds(memberId, visibleComments.ids()));

        return new CommentedSentences(visibleComments.summarizeBySentence(viewedCommentIds));
    }

    @Transactional(readOnly = true)
    public NewCommentCountResponse countNewComments(Long memberId, Long clubId, Long currentPassageId) {
        return countNewComments(memberId, clubId, currentPassageId, false);
    }

    @Transactional(readOnly = true)
    public NewCommentCountResponse countNewCommentsV2(Long memberId, Long clubId, Long currentPassageId) {
        return countNewComments(memberId, clubId, currentPassageId, true);
    }

    private NewCommentCountResponse countNewComments(Long memberId, Long clubId, Long currentPassageId,
                                                    boolean includeAi) {
        log.atInfo().addKeyValue(OPERATION, "comment.countNewComments")
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .log("새 댓글 수를 조회합니다.");
        ClubMember clubMember = findClubMember(memberId, clubId);
        Passage currentPassage = findPassage(currentPassageId);
        clubMember.ensureCanRead(currentPassage);
        int sequence = currentPassage.getSequence().value();
        long count = includeAi
                ? commentRepository.countNewVisibleCommentsWithinProgressWithAi(memberId, clubId, sequence)
                : commentRepository.countNewVisibleCommentsWithinProgress(memberId, clubId, sequence);
        log.atInfo().addKeyValue(OPERATION, "comment.countNewComments").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .addKeyValue("resultCount", count).log("새 댓글 수를 조회했습니다.");
        return new NewCommentCountResponse(count);
    }

    @Transactional(readOnly = true)
    public CommentedSentencesResponse findCommentedSentences(Long memberId, Long clubId, Long currentPassageId) {
        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentences")
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .log("댓글이 있는 문장 목록을 조회합니다.");

        ClubMember clubMember = findClubMember(memberId, clubId);
        Passage currentPassage = findPassage(currentPassageId);

        clubMember.ensureCanRead(currentPassage);

        List<CommentedSentenceResponse> responses = loadClubCommentedSentences(memberId, clubId).values().stream()
                .map(sentence -> toResponse(sentence, currentPassage))
                .sorted(commentedSentenceComparator())
                .toList();
        CommentedSentencesResponse response = new CommentedSentencesResponse(responses);

        log.atInfo().addKeyValue(OPERATION, "comment.findCommentedSentences").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .addKeyValue("resultCount", responses.size()).log("댓글이 있는 문장 목록을 조회했습니다.");
        return response;
    }

    @Transactional(readOnly = true)
    public CommentedSentencesResponse findCommentedSentencesV2(
            Long memberId, Long clubId, Long currentPassageId, CommentedSentenceFilter filter) {
        return findCommentedSentences(memberId, clubId, currentPassageId, filter, false);
    }

    @Transactional(readOnly = true)
    public CommentedSentencesResponse findCommentedSentencesV3(
            Long memberId, Long clubId, Long currentPassageId, CommentedSentenceFilter filter) {
        return findCommentedSentences(memberId, clubId, currentPassageId, filter, true);
    }

    private CommentedSentencesResponse findCommentedSentences(
            Long memberId, Long clubId, Long currentPassageId, CommentedSentenceFilter filter, boolean includeAi) {
        String operation = includeAi ? "comment.findCommentedSentencesV3" : "comment.findCommentedSentencesV2";
        log.atInfo().addKeyValue(OPERATION, operation)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .addKeyValue("filter", filter).log("모임 댓글 문장 목록을 조회합니다.");

        ClubMember clubMember = findClubMember(memberId, clubId);
        Passage currentPassage = findPassage(currentPassageId);
        clubMember.ensureCanRead(currentPassage);

        CommentedSentences sentences = loadClubCommentedSentences(memberId, clubId, includeAi);
        CommentedSentences selected = switch (filter) {
            case ALL -> sentences;
            case NEW -> sentences.withUnreadCommentsUpTo(currentPassage);
        };
        CommentedSentencesResponse response = toResponse(selected.sortedByPositionInBook(), currentPassage);
        log.atInfo().addKeyValue(OPERATION, operation).addKeyValue(RESULT, SUCCESS)
                .addKeyValue(CLUB_ID, clubId).addKeyValue(CURRENT_PASSAGE_ID, currentPassageId)
                .addKeyValue("filter", filter).addKeyValue("resultCount", response.commentedSentences().size())
                .log("모임 댓글 문장 목록을 조회했습니다.");
        return response;
    }

    private CommentedSentences loadClubCommentedSentences(Long memberId, Long clubId) {
        return loadClubCommentedSentences(memberId, clubId, false);
    }

    private CommentedSentences loadClubCommentedSentences(Long memberId, Long clubId, boolean includeAi) {
        List<CommentSentenceRow> commentRows = includeAi
                ? commentRepository.findAllVisibleSentenceRowsByMemberIdAndClubIdWithAi(memberId, clubId)
                : commentRepository.findAllVisibleSentenceRowsByMemberIdAndClubId(memberId, clubId);
        Set<Long> viewedCommentIds = commentRows.isEmpty()
                ? Set.of()
                : new HashSet<>(commentViewRepository.findViewedCommentIds(
                        memberId, commentRows.stream().map(CommentSentenceRow::commentId).toList()));
        return new CommentedSentences(CommentedSentence.summarize(commentRows, viewedCommentIds));
    }

    private CommentedSentencesResponse toResponse(List<CommentedSentence> sentences, Passage currentPassage) {
        return new CommentedSentencesResponse(sentences.stream()
                .map(sentence -> toResponse(sentence, currentPassage))
                .toList());
    }

    @Transactional
    public CommentResponse update(Long memberId, Long commentId, CommentContent content) {
        log.atInfo().addKeyValue(OPERATION, "comment.update").addKeyValue(COMMENT_ID, commentId)
                .log("댓글을 수정합니다.");
        Comment comment = findOwnComment(memberId, commentId, "수정");
        comment.ensureBookAvailable();
        comment.updateContent(content);
        CommentLikeSummary summary = commentLikeRepository.findSummaryByCommentId(memberId, commentId).orElse(null);
        CommentResponse response = CommentResponse.of(comment, memberId, summary == null ? 0 : summary.likeCount(),
                summary != null && summary.likedByMe());
        log.atInfo().addKeyValue(OPERATION, "comment.update").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(COMMENT_ID, commentId).log("댓글을 수정했습니다.");
        return response;
    }

    @Transactional
    public void delete(Long memberId, Long commentId) {
        log.atInfo().addKeyValue(OPERATION, "comment.delete").addKeyValue(COMMENT_ID, commentId)
                .log("댓글을 삭제합니다.");
        Comment comment = findOwnComment(memberId, commentId, "삭제");
        comment.ensureBookAvailable();
        if (comment.getQuestionTargetAiParticipant() != null) {
            aiReplyJobs.cancelForQuestion(commentId);
        }
        commentRepository.delete(comment);
        log.atInfo().addKeyValue(OPERATION, "comment.delete").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(COMMENT_ID, commentId).log("댓글을 삭제했습니다.");
    }

    @Transactional
    public CommentLikeResponse addLike(Long memberId, Long commentId) {
        Comment comment = findLikeableComment(memberId, commentId);
        if (!commentLikeRepository.existsByMemberIdAndCommentId(memberId, commentId)) {
            commentLikeRepository.save(new CommentLike(memberRepository.getReferenceById(memberId), comment));
        }
        return new CommentLikeResponse(commentLikeRepository.countByCommentId(commentId), true);
    }

    @Transactional
    public CommentLikeResponse cancelLike(Long memberId, Long commentId) {
        findLikeableComment(memberId, commentId);
        commentLikeRepository.deleteByMemberIdAndCommentId(memberId, commentId);
        return new CommentLikeResponse(commentLikeRepository.countByCommentId(commentId), false);
    }

    @Transactional
    public void report(Long memberId, Long commentId) {
        log.atInfo().addKeyValue(OPERATION, "comment.report").addKeyValue(COMMENT_ID, commentId)
                .log("댓글을 신고합니다.");
        Comment comment = findVisibleCommentForUpdate(memberId, commentId);
        comment.ensureReportableBy(memberId);
        ensureClubMember(memberId, comment);
        comment.ensureBookAvailable();
        boolean reportCreated = !commentReportRepository.existsByReporterIdAndCommentId(memberId, commentId);
        if (reportCreated) {
            commentReportRepository.save(new CommentReport(memberRepository.getReferenceById(memberId), comment));
        }
        log.atInfo().addKeyValue(OPERATION, "comment.report").addKeyValue(RESULT, SUCCESS)
                .addKeyValue(COMMENT_ID, commentId)
                .addKeyValue("reportCreated", reportCreated)
                .log("댓글 작업을 완료했습니다.");
    }

    private Comment findLikeableComment(Long memberId, Long commentId) {
        Comment comment = findVisibleCommentForUpdate(memberId, commentId);
        ensureClubMember(memberId, comment);
        comment.ensureBookAvailable();
        return comment;
    }

    private Comment findVisibleCommentForUpdate(Long memberId, Long commentId) {
        commentRepository.findByIdForUpdate(commentId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.COMMENT_NOT_FOUND,
                        "댓글이 존재하지 않습니다: commentId=" + commentId,
                        commentContext(commentId)));
        return commentRepository.findVisibleWithContextById(memberId, commentId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.COMMENT_NOT_FOUND,
                        "댓글이 존재하지 않거나 요청자에게 보이지 않습니다: commentId=" + commentId,
                        commentContext(commentId)));
    }

    private void ensureClubMember(Long memberId, Comment comment) {
        if (!comment.isPublicRoomComment()
                && !clubMemberRepository.existsJoinedByMemberIdAndClubId(memberId, comment.getClubId())) {
            throw new ForbiddenException(
                    ErrorCode.NOT_CLUB_MEMBER,
                    "모임에 참여 중인 회원만 댓글을 이용할 수 있습니다: commentId=" + comment.getId(),
                    commentContext(comment.getId()));
        }
    }

    private Comment findOwnComment(Long memberId, Long commentId, String action) {
        Comment comment = commentRepository.findById(commentId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.COMMENT_NOT_FOUND,
                        action + "할 댓글이 존재하지 않습니다: commentId=" + commentId,
                        commentContext(commentId)));
        if (!comment.isWrittenBy(memberId)) {
            throw new ForbiddenException(
                    ErrorCode.NOT_COMMENT_OWNER,
                    "본인의 댓글만 " + action + "할 수 있습니다: commentId=" + commentId,
                    commentContext(commentId));
        }
        ensureClubMember(memberId, comment);
        return comment;
    }

    private SentenceContext validateSentenceContext(Long memberId, Long clubId, Long sentenceId) {
        Club club = clubRepository.findById(clubId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.CLUB_NOT_FOUND,
                        "댓글을 조회하거나 작성할 모임이 존재하지 않습니다: clubId=" + clubId,
                        sentenceContext(clubId, sentenceId)));
        ClubMember clubMember = clubMemberRepository.findJoinedByMemberIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new ForbiddenException(
                        ErrorCode.NOT_CLUB_MEMBER,
                        "모임에 참여 중인 회원만 댓글을 조회하거나 작성할 수 있습니다: clubId=" + clubId,
                        sentenceContext(clubId, sentenceId)));
        Sentence sentence = sentenceRepository.findById(sentenceId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.SENTENCE_NOT_FOUND,
                        "댓글을 조회하거나 작성할 문장이 존재하지 않습니다: sentenceId=" + sentenceId,
                        sentenceContext(clubId, sentenceId)));
        if (!club.isReading(sentence)) {
            throw new NotFoundException(
                    ErrorCode.SENTENCE_NOT_IN_CLUB_BOOK,
                    "해당 모임에서 읽는 문장이 아닙니다: clubId=" + clubId + ", sentenceId=" + sentenceId,
                    sentenceContext(clubId, sentenceId));
        }
        club.ensureBookAvailable();
        return new SentenceContext(clubMember, sentence);
    }

    private record SentenceContext(ClubMember clubMember, Sentence sentence) {
    }

    private ClubMember findClubMember(Long memberId, Long clubId) {
        return clubMemberRepository.findByMemberIdAndClubId(memberId, clubId)
                .orElseThrow(() -> new ForbiddenException(
                        ErrorCode.NOT_CLUB_MEMBER,
                        "모임 참여 정보가 존재하지 않습니다: memberId=" + memberId + ", clubId=" + clubId,
                        Map.of(MEMBER_ID, memberId.toString(), CLUB_ID, clubId.toString())));
    }

    private Passage findPassage(Long passageId) {
        return passageRepository.findById(passageId)
                .orElseThrow(() -> new BadRequestException(
                        ErrorCode.INVALID_REQUEST,
                        "문단이 존재하지 않습니다: passageId=" + passageId,
                        Map.of("passageId", passageId.toString())));
    }

    private PublicRoomSentenceContext validatePublicRoomSentenceContext(Long publicRoomId, Long sentenceId) {
        PublicRoom room = findPublicRoom(publicRoomId);
        Sentence sentence = sentenceRepository.findById(sentenceId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.SENTENCE_NOT_FOUND,
                        "댓글을 조회하거나 작성할 문장이 존재하지 않습니다: sentenceId=" + sentenceId));
        if (!room.isReading(sentence)) {
            throw new NotFoundException(
                    ErrorCode.SENTENCE_NOT_FOUND,
                    "해당 공개방에서 읽는 문장이 아닙니다: publicRoomId=" + publicRoomId
                            + ", sentenceId=" + sentenceId);
        }
        room.ensureBookAvailable();
        return new PublicRoomSentenceContext(room, sentence);
    }

    private record PublicRoomSentenceContext(PublicRoom room, Sentence sentence) {
    }

    private PublicRoom findPublicRoom(Long publicRoomId) {
        return publicRoomRepository.findWithBookById(publicRoomId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PUBLIC_ROOM_NOT_FOUND,
                        "공개방이 존재하지 않습니다: publicRoomId=" + publicRoomId));
    }

    private void markAsViewed(Long memberId, List<Long> commentIds) {
        if (commentIds.isEmpty()) {
            return;
        }
        var viewedCommentIds = new HashSet<>(commentViewRepository.findViewedCommentIds(memberId, commentIds));
        var member = memberRepository.getReferenceById(memberId);
        List<CommentView> newViews = commentIds.stream()
                .filter(commentId -> !viewedCommentIds.contains(commentId))
                .map(commentId -> new CommentView(member, commentRepository.getReferenceById(commentId)))
                .toList();
        commentViewRepository.saveAll(newViews);
    }

    private CommentedSentenceResponse toResponse(CommentedSentence commentedSentence, Passage currentPassage) {
        return new CommentedSentenceResponse(
                commentedSentence.sentenceId(),
                commentedSentence.content(),
                commentedSentence.passageId(),
                commentedSentence.passageSequence().value(),
                commentedSentence.sentenceSequence().value(),
                commentedSentence.isFutureOf(currentPassage),
                commentedSentence.commentCount(),
                commentedSentence.unreadCommentCount(),
                commentedSentence.contentVisibilityFor(currentPassage),
                commentedSentence.latestCommentCreatedAt());
    }

    private Comparator<CommentedSentenceResponse> commentedSentenceComparator() {
        return Comparator.comparingInt(this::sortGroup)
                .thenComparingInt(CommentedSentenceResponse::passageSequence)
                .thenComparingInt(CommentedSentenceResponse::sentenceSequence)
                .thenComparing(CommentedSentenceResponse::sentenceId, Comparator.reverseOrder());
    }

    private int sortGroup(CommentedSentenceResponse response) {
        if (response.unreadCommentCount() == 0) {
            return 2;
        }
        return response.future() ? 1 : 0;
    }

    private Map<String, String> commentContext(Long commentId) {
        return Map.of(COMMENT_ID, commentId.toString());
    }

    private Map<String, String> sentenceContext(Long clubId, Long sentenceId) {
        return Map.of(CLUB_ID, clubId.toString(), SENTENCE_ID, sentenceId.toString());
    }

}
