package yeobaek.backend.member.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.MemberBlock;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.member.dto.BlockedMemberResponse;
import yeobaek.backend.member.repository.MemberBlockRepository;
import yeobaek.backend.member.repository.MemberRepository;
import yeobaek.backend.support.BadRequestException;
import yeobaek.backend.support.ErrorCode;
import yeobaek.backend.support.NotFoundException;

@ExtendWith(MockitoExtension.class)
class MemberBlockServiceTest {

    @Mock
    private MemberRepository memberRepository;

    @Mock
    private MemberBlockRepository memberBlockRepository;

    @InjectMocks
    private MemberBlockService memberBlockService;

    @Test
    @DisplayName("차단 목록에는 대상 회원의 현재 ID와 닉네임이 표시된다")
    void findBlockedMembers() {
        Member blocker = member(1L, "요청자");
        Member blocked = member(2L, "변경된닉네임");
        given(memberBlockRepository.findAllWithBlockedByBlockerId(1L))
                .willReturn(List.of(new MemberBlock(blocker, blocked)));

        var response = memberBlockService.findBlockedMembers(1L);

        assertThat(response.blockedMembers()).containsExactly(new BlockedMemberResponse(2L, "변경된닉네임"));
    }

    @Test
    @DisplayName("본인 차단은 CANNOT_BLOCK_SELF로 거부한다")
    void rejectSelfBlock() {
        assertThatThrownBy(() -> memberBlockService.block(1L, 1L))
                .isInstanceOfSatisfying(BadRequestException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.CANNOT_BLOCK_SELF));
    }

    @Test
    @DisplayName("존재하지 않는 대상은 차단할 수 없다")
    void rejectUnknownBlockTarget() {
        assertThatThrownBy(() -> memberBlockService.block(1L, 2L))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.MEMBER_NOT_FOUND));
    }

    @Test
    @DisplayName("삭제된 대상의 차단 해제는 MEMBER_NOT_FOUND로 거부한다")
    void rejectUnknownUnblockTarget() {
        assertThatThrownBy(() -> memberBlockService.unblock(1L, 2L))
                .isInstanceOfSatisfying(NotFoundException.class,
                        exception -> assertThat(exception.getCode()).isEqualTo(ErrorCode.MEMBER_NOT_FOUND));
    }

    private Member member(Long memberId, String nickname) {
        Member member = new Member(new Nickname(nickname));
        ReflectionTestUtils.setField(member, "id", memberId);
        return member;
    }
}
