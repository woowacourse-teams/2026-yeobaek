package yeobaek.backend.ai.domain;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;

public final class AiProviderOutages {

    private final List<AiProviderCircuitOpening> openings;
    private final LocalDateTime now;
    private final Map<AiProvider, List<Period>> mergedPeriods;

    public AiProviderOutages(List<AiProviderCircuitOpening> openings, LocalDateTime now) {
        this.openings = List.copyOf(openings);
        this.now = now;
        this.mergedPeriods = mergeByProvider();
    }

    // 다른 서버의 시계가 앞서 열린 시각이 현재보다 늦어도 길이를 음수로 만들지 않는다.
    public LocalDateTime endOf(AiProviderCircuitOpening opening) {
        LocalDateTime end = opening.getClosedAt() == null ? now : opening.getClosedAt();
        return later(end, opening.getOpenedAt());
    }

    public Duration durationOf(AiProviderCircuitOpening opening) {
        return Duration.between(opening.getOpenedAt(), endOf(opening));
    }

    public List<AiProviderCircuitOpening> openingsWithin(LocalDateTime from, LocalDateTime to) {
        return openings.stream()
                .filter(opening -> overlaps(opening, from, to))
                .sorted(Comparator.comparing(AiProviderCircuitOpening::getOpenedAt).reversed())
                .toList();
    }

    public long countOpenings(AiProvider provider, LocalDateTime from, LocalDateTime to) {
        return openings.stream()
                .filter(opening -> opening.getProvider() == provider && overlaps(opening, from, to))
                .count();
    }

    public Duration blockedTime(AiProvider provider, LocalDateTime from, LocalDateTime to) {
        Duration total = Duration.ZERO;
        for (Period period : mergedPeriods.getOrDefault(provider, List.of())) {
            LocalDateTime start = later(period.start(), from);
            LocalDateTime end = earlier(period.end(), to);
            if (start.isBefore(end)) {
                total = total.plus(Duration.between(start, end));
            }
        }
        return total;
    }

    public List<AiProviderConcurrentOutage> concurrentOutages(LocalDateTime from, LocalDateTime to) {
        int providerCount = AiProvider.values().length;
        List<Accumulator> accumulators = new ArrayList<>();
        for (int minimum = 1; minimum <= providerCount; minimum++) {
            accumulators.add(new Accumulator(minimum));
        }
        int blockedProviders = 0;
        for (Map.Entry<LocalDateTime, Integer> change : blockedProviderChanges(from, to).entrySet()) {
            int previous = blockedProviders;
            blockedProviders += change.getValue();
            for (Accumulator accumulator : accumulators) {
                accumulator.observe(previous, blockedProviders, change.getKey());
            }
        }
        return accumulators.stream().map(Accumulator::result).toList();
    }

    // 같은 시각에 한 곳이 풀리고 다른 곳이 막히면 증감이 상쇄돼, 막힌 상태가 끊기지 않은 것으로 본다.
    private NavigableMap<LocalDateTime, Integer> blockedProviderChanges(LocalDateTime from, LocalDateTime to) {
        NavigableMap<LocalDateTime, Integer> changes = new TreeMap<>();
        for (List<Period> periods : mergedPeriods.values()) {
            for (Period period : periods) {
                LocalDateTime start = later(period.start(), from);
                LocalDateTime end = earlier(period.end(), to);
                if (start.isBefore(end)) {
                    changes.merge(start, 1, Integer::sum);
                    changes.merge(end, -1, Integer::sum);
                }
            }
        }
        return changes;
    }

    private boolean overlaps(AiProviderCircuitOpening opening, LocalDateTime from, LocalDateTime to) {
        LocalDateTime start = opening.getOpenedAt();
        return start.isBefore(to) && (endOf(opening).isAfter(from) || !start.isBefore(from));
    }

    private Map<AiProvider, List<Period>> mergeByProvider() {
        Map<AiProvider, List<Period>> merged = new EnumMap<>(AiProvider.class);
        List<Period> periods = openings.stream()
                .map(opening -> new Period(opening.getProvider(), opening.getOpenedAt(), endOf(opening)))
                .sorted(Comparator.comparing(Period::start))
                .toList();
        for (Period period : periods) {
            List<Period> providerPeriods = merged.computeIfAbsent(period.provider(), provider -> new ArrayList<>());
            if (!providerPeriods.isEmpty() && !providerPeriods.getLast().end().isBefore(period.start())) {
                providerPeriods.add(providerPeriods.removeLast().extendTo(period.end()));
            } else {
                providerPeriods.add(period);
            }
        }
        return merged;
    }

    private LocalDateTime later(LocalDateTime first, LocalDateTime second) {
        return first.isAfter(second) ? first : second;
    }

    private LocalDateTime earlier(LocalDateTime first, LocalDateTime second) {
        return first.isBefore(second) ? first : second;
    }

    private record Period(AiProvider provider, LocalDateTime start, LocalDateTime end) {

        Period extendTo(LocalDateTime otherEnd) {
            return otherEnd.isAfter(end) ? new Period(provider, start, otherEnd) : this;
        }
    }

    private static final class Accumulator {

        private final int minimum;
        private Duration total = Duration.ZERO;
        private int segmentCount;
        private Duration longest;
        private LocalDateTime longestStartedAt;
        private LocalDateTime segmentStartedAt;

        Accumulator(int minimum) {
            this.minimum = minimum;
        }

        void observe(int previous, int current, LocalDateTime at) {
            if (previous < minimum && current >= minimum) {
                segmentStartedAt = at;
                return;
            }
            if (previous >= minimum && current < minimum) {
                Duration segment = Duration.between(segmentStartedAt, at);
                total = total.plus(segment);
                segmentCount++;
                if (longest == null || segment.compareTo(longest) > 0) {
                    longest = segment;
                    longestStartedAt = segmentStartedAt;
                }
            }
        }

        AiProviderConcurrentOutage result() {
            return new AiProviderConcurrentOutage(minimum, total, segmentCount, longest, longestStartedAt);
        }
    }
}
