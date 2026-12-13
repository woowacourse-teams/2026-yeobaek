package yeobaek.backend.book.domain.vo;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

@Embeddable
public record SentenceContent(@Column(name = "value", columnDefinition = "TEXT", nullable = false) String value) {

    public SentenceContent {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("문장 내용은 공백이 아닌 텍스트여야 합니다.");
        }
    }

    // 서로게이트 쌍을 한 글자로 센다. MySQL CHAR_LENGTH와 같은 기준이다.
    public int characterCount() {
        return value.codePointCount(0, value.length());
    }
}
