package yeobaek.backend.admin.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;
import yeobaek.backend.ai.domain.AiParticipant;
import yeobaek.backend.ai.domain.AiPersona;
import yeobaek.backend.ai.repository.AiPersonaRepository;
import yeobaek.backend.book.domain.Book;
import yeobaek.backend.book.domain.vo.BookTitle;
import yeobaek.backend.club.domain.Club;
import yeobaek.backend.club.domain.vo.ClubName;
import yeobaek.backend.club.domain.vo.JoinCode;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.DatabaseCleaningIntegrationTest;
import yeobaek.backend.support.ErrorCode;

// 실제 삭제 커밋과 다른 트랜잭션의 초대 기록을 확인하므로 테스트 트랜잭션을 사용하지 않는다.
class AdminAiPersonaDeletionIntegrationTest extends DatabaseCleaningIntegrationTest {

    @Autowired
    private AdminAiPersonaService service;
    @Autowired
    private AiPersonaRepository personas;
    @Autowired
    private EntityManager entityManager;
    @Autowired
    private PlatformTransactionManager transactionManager;

    @Test
    @DisplayName("초대한 적 없는 페르소나를 영구 삭제한다")
    void deletesUnusedPersona() {
        Long id = savePersona();

        service.delete(id);

        assertThat(personas.existsById(id)).isFalse();
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    @DisplayName("참여 중인 AI와 추방된 AI 모두 삭제 불가 목록과 삭제 거절을 유지한다")
    void preservesInvitedPersona(boolean expelled) {
        Long id = savePersona();
        invite(id, expelled);

        var response = service.findAll().stream().filter(persona -> persona.personaId().equals(id))
                .findFirst().orElseThrow();
        assertThat(response.deletable()).isFalse();
        assertThat(response.deletionBlockedReason()).isEqualTo("모임에 초대된 적 있는 페르소나는 삭제할 수 없습니다.");
        assertThatThrownBy(() -> service.delete(id))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_IN_USE));
        assertThat(personas.existsById(id)).isTrue();
    }

    /**
     * 목적: 삭제 요청의 이전 조회 이후 초대가 커밋돼도 페르소나와 참여 기록을 보존한다.
     * 방법: 삭제 트랜잭션의 읽기 스냅샷을 만든 뒤 별도 트랜잭션에서 초대하고 조건부 DELETE를 실행한다.
     * 근거: docs/API.md 관리자 AI 페르소나 관리의 삭제 시점 조건 재검사 계약.
     */
    @Test
    @DisplayName("오래된 조회 스냅샷에서도 이후 커밋된 초대 기록을 지우지 않는다")
    void rejectsInvitationCommittedAfterSnapshot() {
        Long id = savePersona();
        assertThat(service.findAll().stream().filter(persona -> persona.personaId().equals(id))
                .findFirst().orElseThrow().deletable()).isTrue();

        assertThatThrownBy(() -> transaction().executeWithoutResult(status -> {
            assertThat(personas.existsById(id)).isTrue();
            invite(id, false);
            service.delete(id);
        })).isInstanceOfSatisfying(BadRequestException.class,
                exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.AI_PERSONA_IN_USE));

        assertThat(personas.existsById(id)).isTrue();
    }

    private Long savePersona() {
        return personas.saveAndFlush(new AiPersona("독서 친구", "123e4567-e89b-12d3-a456-426614174000", "함께 생각한다"))
                .getId();
    }

    private void invite(Long personaId, boolean expelled) {
        var invitation = transaction();
        invitation.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        invitation.executeWithoutResult(status -> {
            var book = new Book(new BookTitle("삭제 정책 도서"), null, null, 1, null, null, null, null, null);
            entityManager.persist(book);
            var club = new Club(new ClubName("독서 모임"), book, new JoinCode("DEL001"));
            entityManager.persist(club);
            var participant = new AiParticipant(club, entityManager.getReference(AiPersona.class, personaId));
            if (expelled) {
                participant.expel();
            }
            entityManager.persist(participant);
        });
    }

    private TransactionTemplate transaction() {
        return new TransactionTemplate(transactionManager);
    }
}
