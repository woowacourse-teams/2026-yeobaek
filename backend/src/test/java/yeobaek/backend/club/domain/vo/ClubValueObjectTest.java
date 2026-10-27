package yeobaek.backend.club.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.Test;

class ClubValueObjectTest {

    @Test
    @DisplayName("같은 모임 이름과 참여 코드는 같은 값이다")
    void clubValuesHaveValueEquality() {
        assertThat(new ClubName("함께 읽기")).isEqualTo(new ClubName("함께 읽기"));
        assertThat(new JoinCode("CODE01")).isEqualTo(new JoinCode("CODE01"));
    }

    @Test
    @DisplayName("참여 코드는 대문자와 숫자로 된 6자리여야 한다")
    void joinCodeRequiresIssuedFormat() {
        assertThatThrownBy(() -> new JoinCode("invalid"))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @RepeatedTest(100)
    @DisplayName("참여 코드는 6자 대문자·숫자로 생성된다")
    void generateSixAlphanumericCode() {
        assertThat(JoinCode.generate().value()).matches("^[A-Z0-9]{6}$");
    }
}
