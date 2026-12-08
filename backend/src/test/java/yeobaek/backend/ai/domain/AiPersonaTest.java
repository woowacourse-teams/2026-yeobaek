package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class AiPersonaTest {

    @Test
    @DisplayName("페르소나를 수정할 때 지정하지 않은 프로필은 유지한다")
    void partialUpdateRetainsUnspecifiedProfile() {
        AiPersona persona = new AiPersona("소크라테스", "images/profile", "질문으로 대화를 이끈다.");

        persona.update("셜록 홈즈", null, "관찰과 추론을 사용한다.");

        assertThat(persona.getName()).isEqualTo("셜록 홈즈");
        assertThat(persona.getProfileImageKey()).isEqualTo("images/profile");
        assertThat(persona.getInstructions()).isEqualTo("관찰과 추론을 사용한다.");
    }

    @ParameterizedTest
    @DisplayName("페르소나를 생성하려면 이름, 프로필 이미지 키, 행동 지침이 모두 필요하다")
    @CsvSource(nullValues = "NULL", textBlock = """
            NULL, images/profile, 질문으로 대화를 이끈다.
            ' ',  images/profile, 질문으로 대화를 이끈다.
            소크라테스, NULL, 질문으로 대화를 이끈다.
            소크라테스, ' ',  질문으로 대화를 이끈다.
            소크라테스, images/profile, NULL
            소크라테스, images/profile, ' '
            """)
    void rejectsMissingRequiredValues(String name, String profileImageKey, String instructions) {
        assertThatThrownBy(() -> new AiPersona(name, profileImageKey, instructions))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
