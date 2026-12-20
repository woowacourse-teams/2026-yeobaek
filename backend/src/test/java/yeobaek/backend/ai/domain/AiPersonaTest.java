package yeobaek.backend.ai.domain;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class AiPersonaTest {

    @Test
    @DisplayName("페르소나를 수정할 때 지정하지 않은 프로필은 유지한다")
    void partialUpdateRetainsUnspecifiedProfile() {
        AiPersona persona = new AiPersona("소크라테스", "123e4567-e89b-12d3-a456-426614174000", "질문으로 대화를 이끈다.");

        persona.update("셜록 홈즈", null, "관찰과 추론을 사용한다.");

        assertThat(persona.getName()).isEqualTo("셜록 홈즈");
        assertThat(persona.getProfileImageKey()).isEqualTo("123e4567-e89b-12d3-a456-426614174000");
        assertThat(persona.getInstructions()).isEqualTo("관찰과 추론을 사용한다.");
    }
}
