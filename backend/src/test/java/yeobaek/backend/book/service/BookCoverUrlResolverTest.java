package yeobaek.backend.book.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.support.storage.S3StorageProperties;

class BookCoverUrlResolverTest {

    @Test
    @DisplayName("UUID는 설정 prefix 아래 확장자 없는 기본 표지 URL로 반환하고 표지가 없으면 null을 반환한다")
    void resolvePublicUrl() {
        var resolver = new BookCoverUrlResolver(
                new S3StorageProperties("bucket", "ap-northeast-2", "https://cover.example///", "custom/prefix"));

        assertThat(resolver.resolve(null)).isNull();
        assertThat(resolver.resolve("123e4567-e89b-12d3-a456-426614174000"))
                .isEqualTo("https://cover.example/custom/prefix/book-covers/123e4567-e89b-12d3-a456-426614174000");
    }
}
