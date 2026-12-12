package yeobaek.backend.member.repository;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import yeobaek.backend.member.domain.Member;
import yeobaek.backend.member.domain.MemberBlock;
import yeobaek.backend.member.domain.vo.Nickname;
import yeobaek.backend.support.IntegrationTest;

class MemberBlockRepositoryTest extends IntegrationTest {

    @Autowired
    private MemberRepository memberRepository;

    @Autowired
    private MemberBlockRepository memberBlockRepository;

    @Test
    @DisplayName("차단 목록은 닉네임 오름차순으로 조회된다")
    void findAllOrdered() {
        Member blocker = memberRepository.save(new Member(new Nickname("민서")));
        Member firstNickname = memberRepository.save(new Member(new Nickname("가람")));
        Member laterNickname = memberRepository.save(new Member(new Nickname("하늘")));
        Member secondNickname = memberRepository.save(new Member(new Nickname("가을")));
        memberBlockRepository.saveAll(List.of(
                new MemberBlock(blocker, laterNickname),
                new MemberBlock(blocker, secondNickname),
                new MemberBlock(blocker, firstNickname)));

        List<MemberBlock> blocks = memberBlockRepository.findAllWithBlockedByBlockerId(blocker.getId());

        assertThat(blocks).extracting(block -> block.getBlocked().getId())
                .containsExactly(firstNickname.getId(), secondNickname.getId(), laterNickname.getId());
    }

    @Test
    @DisplayName("요청한 회원이 차단한 회원 ID만 조회한다")
    void findBlockedMemberIdsByBlockerId() {
        Member blocker = memberRepository.save(new Member(new Nickname("민서")));
        Member otherBlocker = memberRepository.save(new Member(new Nickname("지수")));
        Member firstBlocked = memberRepository.save(new Member(new Nickname("첫 차단")));
        Member secondBlocked = memberRepository.save(new Member(new Nickname("둘째 차단")));
        Member blockedByOther = memberRepository.save(new Member(new Nickname("다른 차단")));
        memberBlockRepository.saveAll(List.of(
                new MemberBlock(blocker, firstBlocked),
                new MemberBlock(blocker, secondBlocked),
                new MemberBlock(otherBlocker, blockedByOther)));

        List<Long> blockedMemberIds = memberBlockRepository.findBlockedMemberIdsByBlockerId(blocker.getId());

        assertThat(blockedMemberIds).containsExactlyInAnyOrder(firstBlocked.getId(), secondBlocked.getId());
    }

}
