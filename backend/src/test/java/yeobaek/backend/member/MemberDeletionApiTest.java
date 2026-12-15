package yeobaek.backend.member;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.persistence.EntityManager;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.jdbc.core.JdbcTemplate;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.Chapter;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.book.domain.vo.ChapterTitle;
import yeobaek.backend.book.domain.vo.ReadingPosition;
import yeobaek.backend.book.domain.vo.SentenceContent;
import yeobaek.backend.book.repository.BookManagementRepository;
import yeobaek.backend.book.repository.ChapterRepository;
import yeobaek.backend.book.repository.PassageRepository;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.club.repository.ClubRepository;
import yeobaek.backend.comment.domain.Comment;
import yeobaek.backend.comment.domain.CommentReport;
import yeobaek.backend.comment.domain.vo.CommentContent;
import yeobaek.backend.comment.repository.CommentReportRepository;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.MemberBlock;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberBlockRepository;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.IntegrationTest;
import yeobaek.backend.publicroom.domain.PublicRoom;
import yeobaek.backend.publicroom.domain.PublicRoomMember;
import yeobaek.backend.publicroom.repository.PublicRoomRepository;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;

class MemberDeletionApiTest extends IntegrationTest {

    @Autowired
    private EntityManager entityManager;

    @Autowired
    private PublicRoomRepository publicRoomRepository;

    @Autowired
    private PublicRoomMemberRepository publicRoomMemberRepository;

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private MemberBlockRepository memberBlockRepository;

    @Autowired
    private BookManagementRepository bookRepository;

    @Autowired
    private ChapterRepository chapterRepository;

    @Autowired
    private PassageRepository passageRepository;

    @Autowired
    private ClubRepository clubRepository;

    @Autowired
    private ClubMemberRepository clubMemberRepository;

    @Autowired
    private CommentRepository commentRepository;

    @Autowired
    private CommentReportRepository commentReportRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    @DisplayName("계정 삭제는 대상 회원의 댓글과 모임 참여·진도를 삭제하고 다른 데이터는 보존한다")
    void deleteMemberData() throws Exception {
        Book book = bookRepository.save(new Book(new BookTitle("회원 탈퇴 테스트 도서"), null, null, 1, null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("1장"), 1));
        Passage passage = passageRepository.save(new Passage(chapter, 1, List.of(new SentenceContent("첫 문장."))));
        Member targetMember = memberRepository.save(new Member(new Nickname("탈퇴 회원")));
        Member remainingMember = memberRepository.save(new Member(new Nickname("잔여 회원")));
        Club sharedClub = clubRepository.save(new Club(new ClubName("공유 모임"), book, new JoinCode("DELETE")));
        Club leftClub = clubRepository.save(new Club(new ClubName("탈퇴한 모임"), book, new JoinCode("LEFT01")));

        ClubMember progressedMembership = new ClubMember(targetMember, sharedClub);
        ReadingPosition position = ReadingPosition.of(passage, passage.getSentences().getFirst(), 0);
        progressedMembership.updateProgress(position, LocalDateTime.of(2026, 9, 3, 10, 0));
        progressedMembership = clubMemberRepository.save(progressedMembership);
        ClubMember leftMembership = new ClubMember(targetMember, leftClub);
        leftMembership.leave();
        leftMembership = clubMemberRepository.save(leftMembership);
        ClubMember remainingMembership = new ClubMember(remainingMember, sharedClub);
        remainingMembership.updateProgress(position, LocalDateTime.of(2026, 9, 3, 11, 0));
        remainingMembership = clubMemberRepository.save(remainingMembership);
        memberBlockRepository.saveAll(List.of(
                new MemberBlock(targetMember, remainingMember),
                new MemberBlock(remainingMember, targetMember)));

        Comment targetComment = commentRepository.save(
                new Comment(progressedMembership, passage.getSentences().getFirst(), new CommentContent("삭제될 댓글")));
        Comment leftTargetComment = commentRepository.save(
                new Comment(leftMembership, passage.getSentences().getFirst(), new CommentContent("탈퇴 모임의 삭제될 댓글")));
        Comment remainingComment = commentRepository.save(
                new Comment(remainingMembership, passage.getSentences().getFirst(), new CommentContent("남을 댓글")));
        commentReportRepository.saveAllAndFlush(List.of(
                new CommentReport(remainingMember, targetComment),
                new CommentReport(targetMember, remainingComment)));
        entityManager.clear();

        mockMvc.perform(delete("/api/members/me")
                        .header("X-Member-Id", targetMember.getId()))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/members/me")
                        .header("X-Member-Id", targetMember.getId()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("MEMBER_NOT_FOUND"));

        assertThat(memberRepository.findAll())
                .extracting(Member::getId)
                .containsExactly(remainingMember.getId());
        assertThat(commentRepository.findAll())
                .extracting(Comment::getId)
                .containsExactly(remainingComment.getId())
                .doesNotContain(targetComment.getId(), leftTargetComment.getId());
        assertThat(clubMemberRepository.findAll())
                .extracting(ClubMember::getId)
                .containsExactly(remainingMembership.getId())
                .doesNotContain(progressedMembership.getId(), leftMembership.getId());
        assertThat(List.of(
                memberBlockRepository.count(),
                commentReportRepository.count(),
                jdbcTemplate.queryForObject("select count(*) from club_member_last_reads", Long.class)))
                .containsExactly(0L, 0L, 1L);
        assertThat(clubRepository.findAll())
                .extracting(Club::getId)
                .containsExactlyInAnyOrder(sharedClub.getId(), leftClub.getId());
    }

    @Test
    @DisplayName("계정을 삭제하면 그 회원의 공개방 방문·진도만 사라진다")
    void deleteOnlyWithdrawnMembersPublicRoomActivity() throws Exception {
        Book book = bookRepository.save(new Book(new BookTitle("독서 도서"), null, null, 2,
                null, null, null, null, null));
        Chapter chapter = chapterRepository.save(new Chapter(book, new ChapterTitle("첫 장"), 1));
        Passage first = passageRepository.save(new Passage(chapter, 1, List.of(new SentenceContent("첫 본문"))));
        Passage second = passageRepository.save(new Passage(chapter, 2, List.of(new SentenceContent("둘째 본문"))));
        PublicRoom room = publicRoomRepository.save(new PublicRoom(book));
        Member leaving = memberRepository.save(new Member(new Nickname("탈퇴 회원")));
        Member remaining = memberRepository.save(new Member(new Nickname("남은 회원")));
        LocalDateTime readAt = LocalDateTime.of(2026, 1, 1, 12, 0);
        saveActivity(leaving, room, first, readAt);
        PublicRoomMember retained = saveActivity(remaining, room, second, readAt.plusHours(1));
        entityManager.flush();
        entityManager.clear();

        mockMvc.perform(delete("/api/members/me")
                        .header("X-Member-Id", leaving.getId()))
                .andExpect(status().isNoContent());

        entityManager.flush();
        entityManager.clear();

        assertThat(publicRoomMemberRepository.findAll()).extracting(PublicRoomMember::getId)
                .containsExactly(retained.getId());
        assertThat(jdbcTemplate.queryForList("select public_room_member_id from public_room_member_last_reads",
                Long.class)).containsExactly(retained.getId());
        assertThat(publicRoomMemberRepository.findReadingsByMemberId(remaining.getId())).singleElement()
                .satisfies(activity -> assertThat(activity)
                        .extracting(result -> result.getLastReadPassage().getId(), PublicRoomMember::getLastReadAt,
                                PublicRoomMember::getLastVisitedAt)
                        .containsExactly(second.getId(), readAt.plusHours(1), readAt.plusHours(1)));
    }

    private PublicRoomMember saveActivity(Member member, PublicRoom room, Passage passage, LocalDateTime at) {
        PublicRoomMember activity = new PublicRoomMember(member, room);
        activity.visit(at);
        activity.updateProgress(ReadingPosition.of(passage, passage.getSentences().getFirst(), 0), at);
        return publicRoomMemberRepository.save(activity);
    }
}
