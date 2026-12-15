package yeobaek.backend.ai.domain;

import java.util.List;
import yeobaek.backend.book.domain.vo.PassageRange;

public class CoveredRanges {

    private final List<PassageRange> ranges;

    public CoveredRanges(List<AiAutoCommentJob> jobs) {
        if (jobs == null) {
            throw new IllegalArgumentException("이미 만든 자동 댓글 작업 목록이 필요합니다.");
        }
        this.ranges = jobs.stream()
                .filter(AiAutoCommentJob::isRangeCovered)
                .map(AiAutoCommentJob::range)
                .toList();
    }

    public List<PassageRange> uncoveredAmong(List<PassageRange> candidates) {
        return candidates.stream()
                .filter(candidate -> ranges.stream().noneMatch(candidate::overlaps))
                .toList();
    }
}
