package yeobaek.backend.ai.domain;

import java.util.List;
import yeobaek.backend.book.domain.vo.PassageRange;

public class ExistingJobRanges {

    private final List<PassageRange> ranges;

    public ExistingJobRanges(List<PassageRange> ranges) {
        if (ranges == null) {
            throw new IllegalArgumentException("이미 만든 작업의 범위 목록이 필요합니다.");
        }
        this.ranges = List.copyOf(ranges);
    }

    public List<PassageRange> newRangesAmong(List<PassageRange> candidates) {
        return candidates.stream()
                .filter(candidate -> ranges.stream().noneMatch(candidate::overlaps))
                .toList();
    }
}
