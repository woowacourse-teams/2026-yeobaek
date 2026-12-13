package yeobaek.backend.book.domain.vo;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

class ProgressRateTest {

    @ParameterizedTest(name = "문단 순서={0}, 문장 순서={1}, 글자 위치={2}, 진도율={3}%")
    @CsvSource({"1, 1, 0, 50", "1, 1, 3, 50", "1, 2, 0, 50", "1, 2, 3, 50", "2, 1, 0, 100"})
    @DisplayName("진도율은 문단 기준이며 같은 문단의 문장과 글자 위치가 달라도 동일하다")
    void calculatesByPassageRegardlessOfSentenceAndCharacterOffset(int passageSequence, int sentenceSequence,
                                                                 int characterOffset, int expectedPercentage) {
        ReadingPosition position = ReadingPositionFixture.at(passageSequence, sentenceSequence, characterOffset);

        ProgressRate progressRate = ProgressRate.calculate(position, new PassageCount(2));

        assertThat(progressRate.value()).isEqualTo(expectedPercentage);
    }

    @ParameterizedTest(name = "전체 {1}개 중 {0}번째 문단이면 {2}%")
    @CsvSource({"1, 4, 25", "3, 4, 75", "4, 4, 100", "1, 8, 13", "2, 3, 67", "57, 200, 29"})
    @DisplayName("문단 순서와 전체 문단 개수로 계산한 진도율을 정수로 반올림한다")
    void calculatesRoundedPercentage(int passageSequence, int totalPassageCount, int expectedPercentage) {
        ProgressRate progressRate = ProgressRate.calculate(
                new ContentSequence(passageSequence), new PassageCount(totalPassageCount));

        assertThat(progressRate.roundedPercentage()).isEqualTo(expectedPercentage);
    }

    @Test
    @DisplayName("읽기 위치의 문단 순서가 전체 문단 개수를 넘으면 진도율을 계산할 수 없다")
    void rejectsReadingPositionBeyondTotalPassageCount() {
        ReadingPosition position = ReadingPositionFixture.at(2, 1, 0);

        assertThatThrownBy(() -> ProgressRate.calculate(position, new PassageCount(1)))
                .isInstanceOf(IllegalArgumentException.class);
    }

}
