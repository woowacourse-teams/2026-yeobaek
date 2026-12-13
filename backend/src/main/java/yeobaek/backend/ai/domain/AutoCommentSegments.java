package yeobaek.backend.ai.domain;

import java.util.ArrayList;
import java.util.List;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.PassageRange;

/**
 * 도서 본문을 AI 자동 댓글 구간으로 나누고, 독자가 곧 읽을 구간을 고른다.
 * 구간 크기와 생성할 구간 수는 초안 정책이라 언제든 바뀔 수 있다.
 * 구간은 번호가 아닌 문단 범위로 다루므로, 정책이 바뀌어도 이미 만든 범위와의 겹침으로 중복을 판단할 수 있다.
 */
public class AutoCommentSegments {

    private static final int TARGET_CHARACTER_COUNT = 1000;
    private static final int UPCOMING_SEGMENT_COUNT = 2;
    private static final int FIRST_SEQUENCE = 1;

    private final List<PassageRange> segments;

    /**
     * @param passageCharacterCounts 도서의 문단 글자 수. 첫 번째 원소가 sequence 1 문단이다.
     */
    public AutoCommentSegments(List<Integer> passageCharacterCounts) {
        if (passageCharacterCounts == null || passageCharacterCounts.isEmpty()) {
            throw new IllegalArgumentException("구간을 나눌 문단이 필요합니다.");
        }
        this.segments = split(passageCharacterCounts);
    }

    /**
     * 독자가 읽은 문단이 속한 구간 다음의 구간들을 반환한다. 책의 끝이면 남은 구간만 반환한다.
     */
    public List<PassageRange> upcomingAfter(ContentSequence readPassage) {
        int next = segmentIndexOf(readPassage) + 1;
        return limitFrom(next);
    }

    /**
     * 아직 읽기 시작하지 않은 독자가 곧 읽을 책 처음의 구간들을 반환한다.
     */
    public List<PassageRange> opening() {
        return limitFrom(0);
    }

    private List<PassageRange> split(List<Integer> characterCounts) {
        List<PassageRange> result = new ArrayList<>();
        int start = FIRST_SEQUENCE;
        int accumulated = 0;
        for (int index = 0; index < characterCounts.size(); index++) {
            int sequence = index + FIRST_SEQUENCE;
            accumulated += requireCount(characterCounts.get(index));
            if (accumulated >= TARGET_CHARACTER_COUNT) {
                result.add(new PassageRange(start, sequence));
                start = sequence + 1;
                accumulated = 0;
            }
        }
        if (start <= characterCounts.size()) {
            result.add(new PassageRange(start, characterCounts.size()));
        }
        return List.copyOf(result);
    }

    private int requireCount(Integer characterCount) {
        if (characterCount == null || characterCount < 0) {
            throw new IllegalArgumentException("문단 글자 수는 0 이상이어야 합니다.");
        }
        return characterCount;
    }

    private int segmentIndexOf(ContentSequence passage) {
        for (int index = 0; index < segments.size(); index++) {
            if (passage.value() <= segments.get(index).to()) {
                return index;
            }
        }
        throw new IllegalArgumentException("도서에 없는 문단입니다: sequence=" + passage.value());
    }

    private List<PassageRange> limitFrom(int fromIndex) {
        int from = Math.min(fromIndex, segments.size());
        int to = Math.min(from + UPCOMING_SEGMENT_COUNT, segments.size());
        return segments.subList(from, to);
    }
}
