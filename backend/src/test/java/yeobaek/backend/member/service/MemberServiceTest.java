package yeobaek.backend.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;

import java.sql.SQLException;
import java.util.Optional;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import yeobaek.backend.club.repository.ClubMemberRepository;
import yeobaek.backend.comment.repository.CommentRepository;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.publicroom.repository.PublicRoomMemberRepository;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;

@ExtendWith(MockitoExtension.class)
class MemberServiceTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private CommentRepository commentRepository;

    @Mock
    private ClubMemberRepository clubMemberRepository;

    @Mock
    private PublicRoomMemberRepository publicRoomMemberRepository;

    @InjectMocks
    private MemberService memberService;

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"uk_other"})
    @DisplayName("회원 생성 중 다른 제약 위반은 변환하지 않고 그대로 전파한다")
    void propagateOtherCreateConstraintViolation(String constraintName) {
        var failure = constraintViolation(constraintName);
        given(memberRepository.saveAndFlush(any(Member.class))).willThrow(failure);

        assertThatThrownBy(() -> memberService.create(new Nickname("민서"))).isSameAs(failure);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"uk_other"})
    @DisplayName("닉네임 변경 중 다른 제약 위반은 변환하지 않고 그대로 전파한다")
    void propagateOtherUpdateConstraintViolation(String constraintName) {
        given(memberRepository.findById(7L)).willReturn(Optional.of(new Member(new Nickname("기존닉네임"))));
        var failure = constraintViolation(constraintName);
        doThrow(failure).when(memberRepository).flush();

        assertThatThrownBy(() -> memberService.updateNickname(7L, new Nickname("새닉네임"))).isSameAs(failure);
    }

    @Test
    @DisplayName("회원 생성 중 원인 없는 무결성 오류는 그대로 전파한다")
    void propagateCreateIntegrityViolationWithoutCause() {
        var failure = new DataIntegrityViolationException("다른 무결성 오류");
        given(memberRepository.saveAndFlush(any(Member.class))).willThrow(failure);

        assertThatThrownBy(() -> memberService.create(new Nickname("민서"))).isSameAs(failure);
    }

    @Test
    @DisplayName("존재하지 않는 회원의 닉네임을 변경하면 예외가 발생한다")
    void rejectMissingMemberOnUpdate() {
        given(memberRepository.findById(7L)).willReturn(Optional.empty());

        assertThatThrownBy(() -> memberService.updateNickname(7L, new Nickname("새닉네임")))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.MEMBER_NOT_FOUND));
    }

    private DataIntegrityViolationException constraintViolation(String constraintName) {
        var violation = new ConstraintViolationException("제약 위반", new SQLException("제약 위반"), constraintName);
        return new DataIntegrityViolationException("저장 실패", new RuntimeException("중간 원인", violation));
    }
}
