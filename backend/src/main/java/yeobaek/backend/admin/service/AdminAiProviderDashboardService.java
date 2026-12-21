package yeobaek.backend.admin.service;

import static yeobaek.backend.support.LogField.OPERATION;
import static yeobaek.backend.support.LogField.RESULT;
import static yeobaek.backend.support.LogField.SUCCESS;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderConcurrentSegmentsResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthDetailResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderMonthlyOutageResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderOpeningResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProviderStateResponse;
import yeobaek.backend.admin.dto.AdminDashboardAiProvidersResponse;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiProviderCircuit;
import yeobaek.backend.ai.domain.AiProviderCircuitOpening;
import yeobaek.backend.ai.domain.AiProviderOutages;
import yeobaek.backend.ai.repository.AiProviderCircuitOpeningRepository;
import yeobaek.backend.ai.repository.AiProviderCircuitRepository;

@Service
@RequiredArgsConstructor
@Slf4j
public class AdminAiProviderDashboardService {

    private static final int MONTHS = 12;
    private static final int RATIO_SCALE = 6;

    private final AiProviderCircuitRepository circuitRepository;
    private final AiProviderCircuitOpeningRepository openingRepository;

    @Transactional(readOnly = true)
    public AdminDashboardAiProvidersResponse findProviderOutages() {
        return findProviderOutages(LocalDateTime.now());
    }

    AdminDashboardAiProvidersResponse findProviderOutages(LocalDateTime now) {
        YearMonth current = YearMonth.from(now);
        YearMonth first = current.minusMonths(MONTHS - 1);
        AiProviderOutages outages = new AiProviderOutages(
                openingRepository.findOverlapping(startOf(first), now), now);
        List<AdminDashboardAiProviderMonthResponse> months = IntStream.range(0, MONTHS)
                .mapToObj(first::plusMonths)
                .map(month -> summarize(outages, month, now))
                .toList();
        var response = new AdminDashboardAiProvidersResponse(currentStates(), months);
        log.atInfo().addKeyValue(OPERATION, "admin.dashboard.findAiProviderOutages").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("blockedProviders", response.providers().stream()
                        .filter(AdminDashboardAiProviderStateResponse::blocked)
                        .map(AdminDashboardAiProviderStateResponse::provider)
                        .toList())
                .log("관리자 AI 제공자 차단 현황을 조회했습니다.");
        return response;
    }

    @Transactional(readOnly = true)
    public AdminDashboardAiProviderMonthDetailResponse findMonthOutages(YearMonth month) {
        return findMonthOutages(month, LocalDateTime.now());
    }

    AdminDashboardAiProviderMonthDetailResponse findMonthOutages(YearMonth month, LocalDateTime now) {
        LocalDateTime from = startOf(month);
        LocalDateTime to = endOf(month, now);
        AiProviderOutages outages = new AiProviderOutages(openingRepository.findOverlapping(from, to), now);
        List<AdminDashboardAiProviderOpeningResponse> openings = outages.openingsWithin(from, to).stream()
                .map(opening -> new AdminDashboardAiProviderOpeningResponse(
                        opening.getProvider(),
                        opening.getCause(),
                        opening.getOpenedAt(),
                        opening.getClosedAt(),
                        outages.durationOf(opening).toMillis()))
                .toList();
        List<AdminDashboardAiProviderConcurrentSegmentsResponse> concurrent = outages.concurrentOutages(from, to)
                .stream()
                .map(outage -> new AdminDashboardAiProviderConcurrentSegmentsResponse(
                        outage.minimumBlockedProviders(),
                        outage.segmentCount(),
                        outage.longestSegment() == null ? null : outage.longestSegment().toMillis(),
                        outage.longestSegmentStartedAt()))
                .toList();
        log.atInfo().addKeyValue(OPERATION, "admin.dashboard.findAiProviderMonthOutages").addKeyValue(RESULT, SUCCESS)
                .addKeyValue("month", month.toString())
                .addKeyValue("resultCount", openings.size())
                .log("관리자 AI 제공자 월별 차단 이력을 조회했습니다.");
        return new AdminDashboardAiProviderMonthDetailResponse(month, openings, concurrent);
    }

    private List<AdminDashboardAiProviderStateResponse> currentStates() {
        Map<AiProvider, AiProviderCircuit> circuits = circuitRepository.findAll().stream()
                .collect(Collectors.toMap(AiProviderCircuit::getProvider, Function.identity(),
                        (first, second) -> first, () -> new EnumMap<>(AiProvider.class)));
        Map<AiProvider, String> causes = openingRepository.findByClosedAtIsNull().stream()
                .collect(Collectors.toMap(AiProviderCircuitOpening::getProvider, AiProviderCircuitOpening::getCause,
                        (first, second) -> second, () -> new EnumMap<>(AiProvider.class)));
        return Arrays.stream(AiProvider.values())
                .map(provider -> {
                    AiProviderCircuit circuit = circuits.get(provider);
                    if (circuit == null || !circuit.isOpen()) {
                        return new AdminDashboardAiProviderStateResponse(provider, false, null, null, null);
                    }
                    return new AdminDashboardAiProviderStateResponse(provider, true, circuit.getOpenedAt(),
                            causes.get(provider), circuit.getNextProbeAt());
                })
                .toList();
    }

    private AdminDashboardAiProviderMonthResponse summarize(AiProviderOutages outages, YearMonth month,
                                                            LocalDateTime now) {
        LocalDateTime from = startOf(month);
        LocalDateTime to = endOf(month, now);
        Duration elapsed = Duration.between(from, to);
        List<AdminDashboardAiProviderMonthlyOutageResponse> providers = Arrays.stream(AiProvider.values())
                .map(provider -> {
                    Duration blocked = outages.blockedTime(provider, from, to);
                    return new AdminDashboardAiProviderMonthlyOutageResponse(provider,
                            outages.countOpenings(provider, from, to), blocked.toMillis(),
                            BigDecimal.ONE.subtract(ratio(blocked, elapsed, RoundingMode.UP)));
                })
                .toList();
        List<AdminDashboardAiProviderConcurrentOutageResponse> concurrent = outages.concurrentOutages(from, to)
                .stream()
                .map(outage -> new AdminDashboardAiProviderConcurrentOutageResponse(
                        outage.minimumBlockedProviders(),
                        outage.blockedTime().toMillis(),
                        ratio(outage.blockedTime(), elapsed, RoundingMode.UP)))
                .toList();
        return new AdminDashboardAiProviderMonthResponse(month, elapsed.toMillis(), providers, concurrent);
    }

    // 짧은 차단도 0으로 사라지지 않도록 비율은 올림한다. 가용률은 1에서 올림한 비율을 빼므로 내림이 된다.
    private BigDecimal ratio(Duration part, Duration whole, RoundingMode roundingMode) {
        if (whole.isZero()) {
            return BigDecimal.ZERO.setScale(RATIO_SCALE);
        }
        return BigDecimal.valueOf(part.toMillis())
                .divide(BigDecimal.valueOf(whole.toMillis()), RATIO_SCALE, roundingMode);
    }

    private LocalDateTime startOf(YearMonth month) {
        return month.atDay(1).atStartOfDay();
    }

    private LocalDateTime endOf(YearMonth month, LocalDateTime now) {
        LocalDateTime end = month.plusMonths(1).atDay(1).atStartOfDay();
        if (end.isAfter(now)) {
            return now.isAfter(startOf(month)) ? now : startOf(month);
        }
        return end;
    }
}
