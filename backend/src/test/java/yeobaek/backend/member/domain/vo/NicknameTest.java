package yeobaek.backend.member.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

class NicknameTest {

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", " ", "   "})
    @DisplayName("닉네임은 비어 있거나 공백뿐이면 거절한다")
    void rejectsInvalidValue(String value) {
        assertThatThrownBy(() -> new Nickname(value)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("닉네임은 20자를 초과하면 거절한다")
    void rejectsTooLongValue() {
        assertThatThrownBy(() -> new Nickname("가".repeat(21))).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("닉네임은 1자와 20자를 허용하고 앞뒤 공백을 보존한다")
    void preservesAcceptedValue() {
        assertThat(new Nickname("가").value()).isEqualTo("가");
        assertThat(new Nickname("가".repeat(20)).value()).hasSize(20);
        assertThat(new Nickname(" 독자 ").value()).isEqualTo(" 독자 ");
    }
}
