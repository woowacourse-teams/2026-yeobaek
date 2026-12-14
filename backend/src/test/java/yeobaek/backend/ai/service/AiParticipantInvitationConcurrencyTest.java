package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.dto.AiParticipantResponse;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.ClubMember;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;
import yeobaek.backend.support.ErrorCode;

// 두 초대 요청의 실제 트랜잭션과 잠금을 검증하므로 테스트 트랜잭션을 사용하지 않는다.
class AiParticipantInvitationConcurrencyTest extends DatabaseCleaningIntegrationTest {

    @Autowired
    private EntityManager entityManager;
    @Autowired
    private AiParticipantService participantService;
    @Autowired
    private PlatformTransactionManager transactionManager;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    /**
     * 목적: 두 회원이 같은 페르소나를 동시에 초대해도 참여자는 하나만 생기고, 늦은 요청은 중복 초대로 응답한다.
     * 방법: 첫 초대 트랜잭션을 커밋하기 전에 두 번째 초대를 보내, 첫 초대를 기다린 뒤 거절되는지 확인한다.
     *      추방했던 참여자를 복원하는 경우와 처음 초대하는 경우를 모두 확인한다.
     */
    @ParameterizedTest(name = "추방했던 참여자가 있음 = {0}")
    @ValueSource(booleans = {true, false})
    @DisplayName("같은 페르소나를 동시에 초대하면 한 요청만 성공하고 나머지는 중복 초대로 거절한다")
    void acceptsOnlyOneOfConcurrentInvitations(boolean expelledBefore) throws Exception {
        var transaction = new TransactionTemplate(transactionManager);
        Fixture fixture = transaction.execute(status -> prepare(expelledBefore));

        var firstInvited = new CountDownLatch(1);
        var releaseFirst = new CountDownLatch(1);
        try (var executor = Executors.newFixedThreadPool(2)) {
            Future<AiParticipantResponse> first = executor.submit(() -> transaction.execute(status -> {
                AiParticipantResponse response = fixture.invite(participantService);
                firstInvited.countDown();
                awaitRelease(releaseFirst);
                return response;
            }));
            assertThat(firstInvited.await(5, TimeUnit.SECONDS)).isTrue();

            Future<AiParticipantResponse> second = executor.submit(() -> fixture.invite(participantService));
            try {
                assertThatThrownBy(() -> second.get(500, TimeUnit.MILLISECONDS)).isInstanceOf(TimeoutException.class);
            } finally {
                releaseFirst.countDown();
            }

            AiParticipantResponse accepted = first.get(5, TimeUnit.SECONDS);
            assertThatThrownBy(() -> second.get(5, TimeUnit.SECONDS))
                    .isInstanceOf(ExecutionException.class)
                    .cause()
                    .isInstanceOfSatisfying(BadRequestException.class,
                            exception -> assertThat(exception.getCode())
                                    .isEqualTo(ErrorCode.AI_ALREADY_PARTICIPATING));
            if (expelledBefore) {
                assertThat(accepted.aiParticipantId()).isEqualTo(fixture.expelledParticipantId());
            }
        }
        assertThat(participatingCount(fixture.clubId())).isOne();
    }

    private Fixture prepare(boolean expelledBefore) {
        var book = new Book(new BookTitle("AI 동시 초대 도서"), null, null, 1, null, null, null, null, null);
        entityManager.persist(book);
        var club = new Club(new ClubName("동시 초대 모임"), book, new JoinCode("AIINV1"));
        entityManager.persist(club);
        var member = new Member(new Nickname("초대하는 회원"));
        entityManager.persist(member);
        entityManager.persist(new ClubMember(member, club));
        var persona = new AiPersona("독서 친구", "book-covers/ai-personas/image", "함께 생각한다");
        entityManager.persist(persona);

        Long expelledParticipantId = null;
        if (expelledBefore) {
            var expelled = new AiParticipant(club, persona);
            expelled.expel();
            entityManager.persist(expelled);
            expelledParticipantId = expelled.getId();
        }
        return new Fixture(member.getId(), club.getId(), persona.getId(), expelledParticipantId);
    }

    private Long participatingCount(Long clubId) {
        return jdbcTemplate.queryForObject(
                "select count(*) from ai_participants where club_id = ? and active = true", Long.class, clubId);
    }

    private void awaitRelease(CountDownLatch releaseFirst) {
        try {
            if (!releaseFirst.await(5, TimeUnit.SECONDS)) {
                throw new IllegalStateException("첫 초대 트랜잭션을 해제하지 못했습니다.");
            }
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("동시 초대 테스트 대기가 중단되었습니다.", exception);
        }
    }

    private record Fixture(Long memberId, Long clubId, Long personaId, Long expelledParticipantId) {

        AiParticipantResponse invite(AiParticipantService service) {
            return service.invite(memberId, clubId, personaId);
        }
    }
}
