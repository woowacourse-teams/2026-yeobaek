package yeobaek.backend.publicroom.service;

import java.time.LocalDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.Sentence;
import yeobaek.backend.book.domain.vo.PassageRange;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.dto.PassageResponse;
import yeobaek.backend.book.dto.PassagesResponse;
import yeobaek.backend.book.dto.SentenceResponse;
import yeobaek.backend.book.repository.AuthorBookRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.book.repository.SentenceRepository;
import yeobaek.backend.book.service.BookCoverUrlResolver;
import yeobaek.backend.club.dto.ClubBookResponse;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.comment.repository.SentenceCommentCount;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.domain.PublicRoomMember;
import yeobaek.backend.publicroom.dto.PublicRoomDetailResponse;
import yeobaek.backend.publicroom.dto.PublicRoomDetailedProgressResponse;
import yeobaek.backend.publicroom.dto.PublicRoomPreciseProgressResponse;
import yeobaek.backend.publicroom.dto.PublicRoomProgressResponse;
import yeobaek.backend.publicroom.dto.PublicRoomResponse;
import yeobaek.backend.publicroom.dto.PublicRoomSort;
import yeobaek.backend.publicroom.dto.PublicRoomsResponse;
import yeobaek.backend.publicroom.dto.VisitedPublicRoomResponse;
import yeobaek.backend.publicroom.dto.VisitedPublicRoomsResponse;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.publicroom.repository.PublicRoomVisitorCount;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;

@Service
@RequiredArgsConstructor
public class PublicRoomService {

    private static final int MAX_RANGE_SIZE = 100;
    private static final int SENTENCE_START_CHARACTER_OFFSET = 0;

    private final PublicRoomRepository publicRoomRepository;
    private final PublicRoomMemberRepository publicRoomMemberRepository;
    private final MemberRepository memberRepository;
    private final PassageRepository passageRepository;
    private final SentenceRepository sentenceRepository;
    private final CommentRepository commentRepository;
    private final AuthorBookRepository authorBookRepository;
    private final BookCoverUrlResolver bookCoverUrlResolver;

    @Transactional(readOnly = true)
    public PublicRoomsResponse findAll(Long memberId, PublicRoomSort sort, String keyword) {
        List<PublicRoom> rooms = search(keyword);
        Map<Long, PublicRoomMember> memberships = memberships(memberId, rooms);
        Map<Long, Long> visitorCounts = visitorCounts(rooms);
        Map<Long, List<String>> authorNames = authorNames(rooms.stream()
                .map(room -> room.getBook().getId()).toList());
        Comparator<PublicRoom> comparator = switch (sort) {
            case MOST_VISITED -> Comparator
                    .comparingLong((PublicRoom room) -> visitorCounts.getOrDefault(room.getId(), 0L))
                    .reversed();
        };
        return new PublicRoomsResponse(rooms.stream()
                .sorted(comparator)
                .map(room -> toResponse(room, memberships.get(room.getId()), authorNames))
                .toList());
    }

    @Transactional(readOnly = true)
    public VisitedPublicRoomsResponse findVisited(Long memberId) {
        List<PublicRoomMember> memberships = publicRoomMemberRepository.findVisitedActiveByMemberId(memberId);
        Map<Long, List<String>> authorNames = authorNames(memberships.stream()
                .map(membership -> membership.getPublicRoom().getBook().getId()).toList());
        return new VisitedPublicRoomsResponse(memberships.stream()
                .map(membership -> {
                    PublicRoom room = membership.getPublicRoom();
                    return new VisitedPublicRoomResponse(room.getId(), toBook(room.getBook(), authorNames),
                            toProgress(membership), membership.getLastVisitedAt());
                })
                .toList());
    }

    @Transactional(readOnly = true)
    public PublicRoomDetailResponse findDetail(Long memberId, Long publicRoomId) {
        PublicRoom room = findRoom(publicRoomId);
        PublicRoomMember membership = publicRoomMemberRepository.findByMemberIdAndPublicRoomId(memberId, publicRoomId)
                .orElse(null);
        Map<Long, List<String>> authorNames = authorNames(List.of(room.getBook().getId()));
        return new PublicRoomDetailResponse(room.getId(), toBook(room.getBook(), authorNames),
                toDetailedProgress(membership), membership == null ? null : membership.getLastVisitedAt());
    }

    @Transactional
    public void visit(Long memberId, Long publicRoomId) {
        PublicRoom room = findRoomForUpdate(publicRoomId);
        room.ensureBookAvailable();
        PublicRoomMember membership = publicRoomMemberRepository.findByMemberIdAndPublicRoomId(memberId, publicRoomId)
                .orElseGet(() -> publicRoomMemberRepository.save(new PublicRoomMember(
                        memberRepository.getReferenceById(memberId), room)));
        membership.visit(LocalDateTime.now());
    }

    @Transactional(readOnly = true)
    public PassagesResponse findPassages(Long memberId, Long publicRoomId, int from, int to) {
        PassageRange range = new PassageRange(from, to);
        if (range.size() > MAX_RANGE_SIZE) {
            throw new IllegalArgumentException("본문은 한 번에 최대 " + MAX_RANGE_SIZE + "개까지 조회할 수 있습니다.");
        }
        PublicRoom room = findRoom(publicRoomId);
        room.ensureBookAvailable();
        List<Passage> passages = passageRepository.findRangeByBookId(
                room.getBook().getId(), range.from(), range.to());
        List<Long> sentenceIds = passages.stream()
                .flatMap(passage -> passage.getSentences().stream())
                .map(sentence -> sentence.getId())
                .toList();
        Map<Long, Long> counts = countComments(memberId, room.getId(), sentenceIds);
        return new PassagesResponse(passages.stream()
                .map(passage -> new PassageResponse(passage.getId(), passage.getSequence().value(),
                        passage.getChapter().getId(), passage.getSentences().stream()
                        .map(sentence -> new SentenceResponse(sentence.getId(), sentence.getSequence().value(),
                                sentence.getContent(), counts.getOrDefault(sentence.getId(), 0L)))
                        .toList()))
                .toList());
    }

    @Transactional
    public PublicRoomProgressResponse updateProgress(Long memberId, Long publicRoomId, Long passageId) {
        PublicRoom room = findRoomForUpdate(publicRoomId);
        Passage passage = passageRepository.findById(passageId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PASSAGE_NOT_FOUND,
                        "진도를 갱신할 본문이 존재하지 않습니다: passageId=" + passageId));
        if (!room.isReading(passage)) {
            throw new NotFoundException(
                    ErrorCode.PASSAGE_NOT_FOUND,
                    "공개방 도서에 속하지 않는 본문입니다: passageId=" + passageId);
        }
        room.ensureBookAvailable();
        PublicRoomMember membership = publicRoomMemberRepository.findByMemberIdAndPublicRoomId(memberId, publicRoomId)
                .orElseGet(() -> publicRoomMemberRepository.save(new PublicRoomMember(
                        memberRepository.getReferenceById(memberId), room)));
        ReadingPosition position = ReadingPosition.of(
                passage, passage.getSentences().getFirst(), SENTENCE_START_CHARACTER_OFFSET);
        membership.updateProgress(position, LocalDateTime.now());
        return toProgress(membership);
    }

    @Transactional
    public PublicRoomPreciseProgressResponse updateProgress(Long memberId, Long publicRoomId, Long passageId,
                                                           Long sentenceId, int characterOffset) {
        PublicRoom room = findRoomForUpdate(publicRoomId);
        Passage passage = passageRepository.findById(passageId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PASSAGE_NOT_FOUND,
                        "진도를 갱신할 본문이 존재하지 않습니다: passageId=" + passageId));
        if (!room.isReading(passage)) {
            throw new NotFoundException(
                    ErrorCode.PASSAGE_NOT_FOUND,
                    "공개방 도서에 속하지 않는 본문입니다: passageId=" + passageId);
        }
        room.ensureBookAvailable();
        Sentence sentence = sentenceRepository.findById(sentenceId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.SENTENCE_NOT_FOUND,
                        "진도를 갱신할 문장이 존재하지 않습니다: sentenceId=" + sentenceId));
        ReadingPosition position = ReadingPosition.of(passage, sentence, characterOffset);
        PublicRoomMember membership = publicRoomMemberRepository.findByMemberIdAndPublicRoomId(memberId, publicRoomId)
                .orElseGet(() -> publicRoomMemberRepository.save(new PublicRoomMember(
                        memberRepository.getReferenceById(memberId), room)));
        membership.updateProgress(position, LocalDateTime.now());
        return new PublicRoomPreciseProgressResponse(
                position.getPassage().getId(), position.getSentence().getId(), position.getCharacterOffset().value());
    }

    private List<PublicRoom> search(String keyword) {
        if (keyword == null || keyword.isBlank()) {
            return publicRoomRepository.findAllActiveWithBook();
        }
        return publicRoomRepository.searchActiveByTitleOrAuthorName(keyword);
    }

    private PublicRoom findRoom(Long publicRoomId) {
        return publicRoomRepository.findWithBookById(publicRoomId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PUBLIC_ROOM_NOT_FOUND,
                        "공개방이 존재하지 않습니다: publicRoomId=" + publicRoomId));
    }

    private PublicRoom findRoomForUpdate(Long publicRoomId) {
        return publicRoomRepository.findWithBookByIdForUpdate(publicRoomId)
                .orElseThrow(() -> new NotFoundException(
                        ErrorCode.PUBLIC_ROOM_NOT_FOUND,
                        "공개방이 존재하지 않습니다: publicRoomId=" + publicRoomId));
    }

    private Map<Long, PublicRoomMember> memberships(Long memberId, List<PublicRoom> rooms) {
        if (rooms.isEmpty()) {
            return Map.of();
        }
        return publicRoomMemberRepository.findAllByMemberIdAndPublicRoomIdIn(
                        memberId, rooms.stream().map(PublicRoom::getId).toList()).stream()
                .collect(Collectors.toMap(membership -> membership.getPublicRoom().getId(), Function.identity()));
    }

    private Map<Long, Long> visitorCounts(List<PublicRoom> rooms) {
        if (rooms.isEmpty()) {
            return Map.of();
        }
        return publicRoomMemberRepository.countVisitorsByPublicRoomIds(
                        rooms.stream().map(PublicRoom::getId).toList()).stream()
                .collect(Collectors.toMap(PublicRoomVisitorCount::getPublicRoomId,
                        PublicRoomVisitorCount::getVisitorCount));
    }

    private Map<Long, List<String>> authorNames(List<Long> bookIds) {
        if (bookIds.isEmpty()) {
            return Map.of();
        }
        return authorBookRepository.findAllWithAuthorByBookIdIn(bookIds).stream()
                .collect(Collectors.groupingBy(authorBook -> authorBook.getBook().getId(),
                        Collectors.mapping(authorBook -> authorBook.getAuthor().getName().value(),
                                Collectors.toList())));
    }

    private PublicRoomResponse toResponse(PublicRoom room, PublicRoomMember membership,
                                          Map<Long, List<String>> authorNames) {
        return new PublicRoomResponse(room.getId(), toBook(room.getBook(), authorNames), toProgress(membership));
    }

    private ClubBookResponse toBook(Book book, Map<Long, List<String>> authorNames) {
        return ClubBookResponse.of(book, authorNames.getOrDefault(book.getId(), List.of()),
                bookCoverUrlResolver.resolve(book.getCoverImageKey()));
    }

    private PublicRoomProgressResponse toProgress(PublicRoomMember membership) {
        if (membership == null || !membership.hasProgress()) {
            return null;
        }
        return new PublicRoomProgressResponse(membership.getLastReadPassage().getSequence().value(),
                membership.progressRate(), membership.getLastReadAt());
    }

    private PublicRoomDetailedProgressResponse toDetailedProgress(PublicRoomMember membership) {
        if (membership == null || !membership.hasProgress()) {
            return null;
        }
        ReadingPosition position = membership.getLastReadPosition();
        Long sentenceId;
        int characterOffset;
        if (position.getSentence() == null || position.getCharacterOffset() == null) {
            sentenceId = position.getPassage().getSentences().getFirst().getId();
            characterOffset = SENTENCE_START_CHARACTER_OFFSET;
        } else {
            sentenceId = position.getSentence().getId();
            characterOffset = position.getCharacterOffset().value();
        }
        return new PublicRoomDetailedProgressResponse(position.passageSequence().value(), sentenceId, characterOffset,
                membership.progressRate(), membership.getLastReadAt());
    }

    private Map<Long, Long> countComments(Long memberId, Long publicRoomId, List<Long> sentenceIds) {
        if (sentenceIds.isEmpty()) {
            return Map.of();
        }
        return commentRepository.countVisibleInPublicRoom(memberId, publicRoomId, sentenceIds).stream()
                .collect(Collectors.toMap(SentenceCommentCount::getSentenceId, SentenceCommentCount::getCommentCount));
    }
}
