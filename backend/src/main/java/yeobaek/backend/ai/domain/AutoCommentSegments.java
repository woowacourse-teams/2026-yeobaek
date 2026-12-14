package yeobaek.backend.ai.domain;

import java.util.ArrayList;
import java.util.List;
import yeobaek.backend.book.domain.Passage;
import yeobaek.backend.book.domain.vo.ContentSequence;
import yeobaek.backend.book.domain.vo.PassageRange;

public class AutoCommentSegments {

    private static final int TARGET_CHARACTER_COUNT = 1000;
    private static final int UPCOMING_SEGMENT_COUNT = 2;
    private static final int FIRST_SEQUENCE = 1;

    private final List<PassageRange> segments;

    public AutoCommentSegments(List<Integer> characterCountsInSequenceOrder) {
        if (characterCountsInSequenceOrder == null || characterCountsInSequenceOrder.isEmpty()) {
            throw new IllegalArgumentException("구간을 나눌 문단이 필요합니다.");
        }
        this.segments = split(characterCountsInSequenceOrder);
    }

    public List<PassageRange> upcomingAfter(Passage lastReadPassage) {
        if (lastReadPassage == null) {
            return limitFrom(0);
        }
        return upcomingAfter(lastReadPassage.getSequence());
    }

    public List<PassageRange> upcomingAfter(ContentSequence readPassage) {
        int next = segmentIndexOf(readPassage) + 1;
        return limitFrom(next);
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
