package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import java.time.Duration;
import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiGenerationOrigin;
import yeobaek.backend.ai.domain.AiProvider;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.comment.domain.vo.CommentContent;

@ExtendWith(MockitoExtension.class)
class AiCommentGeneratorsTest {

    private static final AiReplyPrompt PROMPT = new AiReplyPrompt(
            "지침", "책", List.of("저자"), "문장", List.of("문단"), "질문");
    private static final AiAutoCommentPrompt AUTO_COMMENT_PROMPT = new AiAutoCommentPrompt(
            "지침", "책", List.of("저자"), null, List.of(List.of("문장")));
    private static final CommentContent ANSWER = new CommentContent("답변");
    private static final AiGenerationAttempts FIRST_TRY = afterUnusableOutputs("없음");

    @Mock
    private AiCommentGenerator openAi;
    @Mock
    private AiCommentGenerator anthropic;
    @Mock
    private AiCommentGenerator gemini;
    @Mock
    private AiProviderCircuits circuits;

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    @BeforeEach
    void setUpGenerators() {
        configure(openAi, AiProvider.OPENAI, "gpt-4.1-mini");
        configure(anthropic, AiProvider.ANTHROPIC, "claude-haiku-5-5");
        configure(gemini, AiProvider.GEMINI, "gemini-3.5-flash-lite");
    }

    /**
     * 목적: 장애가 난 서비스를 사용자 요청마다 다시 시도하지 않고, 정해 둔 순서의 다음 서비스로 바로 생성한다.
     * 방법: 끊긴 서비스를 건너뛰고 순서상 다음 서비스로 생성해 그 서비스와 모델을 출처로 돌려주는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("끊긴 서비스를 건너뛰고 다음 서비스로 생성해 출처를 함께 돌려준다")
    void skipsOpenProvider() {
        given(circuits.openProviders()).willReturn(EnumSet.of(AiProvider.OPENAI));
        given(anthropic.generateReply(PROMPT)).willReturn(ANSWER);

        var generated = generators().generateReply(PROMPT, FIRST_TRY);

        assertThat(generated).isEqualTo(new AiCommentGenerators.Generated<>(ANSWER,
                AiGenerationOrigin.of(AiProvider.ANTHROPIC, "claude-haiku-5-5")));
        verify(openAi, never()).generateReply(any());
        verify(circuits).recordSuccess(AiProvider.ANTHROPIC);
    }

    /**
     * 목적: 서비스 사용 순서를 선언 위치가 아니라 정해 둔 정책으로 드러내고, 앞 서비스가 끊겼을 때만 다음 서비스를 쓴다.
     * 방법: 주입 순서를 뒤섞은 채 끊긴 서비스 조합마다 어느 서비스로 생성하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @ParameterizedTest(name = "끊김 {0} → {1}")
    @CsvSource({
            "없음, OPENAI",
            "OPENAI, ANTHROPIC",
            "ANTHROPIC, OPENAI",
            "OPENAI;ANTHROPIC, GEMINI"
    })
    @DisplayName("OpenAI, Haiku, Gemini 순으로 끊기지 않은 첫 서비스를 쓴다")
    void usesProviderOrder(String openProviders, AiProvider expected) {
        Set<AiProvider> open = EnumSet.noneOf(AiProvider.class);
        if (!"없음".equals(openProviders)) {
            for (String provider : openProviders.split(";")) {
                open.add(AiProvider.valueOf(provider));
            }
        }
        given(circuits.openProviders()).willReturn(open);
        lenient().when(openAi.generateReply(PROMPT)).thenReturn(ANSWER);
        lenient().when(anthropic.generateReply(PROMPT)).thenReturn(ANSWER);
        lenient().when(gemini.generateReply(PROMPT)).thenReturn(ANSWER);

        var generated = new AiCommentGenerators(List.of(gemini, anthropic, openAi), circuits, registry)
                .generateReply(PROMPT, FIRST_TRY);

        assertThat(generated.origin().source().name()).isEqualTo(expected.name());
    }

    @Test
    @DisplayName("모든 AI 서비스가 사용 순서에 들어 있다")
    void orderCoversEveryProvider() {
        assertThat(AiCommentGenerators.PROVIDER_ORDER).containsExactlyInAnyOrder(AiProvider.values());
    }

    @Test
    @DisplayName("키를 설정하지 않은 서비스는 쓰지 않는다")
    void skipsUnconfiguredProvider() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.isConfigured()).willReturn(false);
        given(anthropic.generateReply(PROMPT)).willReturn(ANSWER);

        assertThat(generators().generateReply(PROMPT, FIRST_TRY).origin().model()).isEqualTo("claude-haiku-5-5");
    }

    @Test
    @DisplayName("모든 서비스를 쓸 수 없으면 호출하지 않고 쓸 수 있는 서비스가 없다는 실패로 끝낸다")
    void failsWithoutCallWhenNoProviderIsAvailable() {
        given(circuits.openProviders()).willReturn(EnumSet.allOf(AiProvider.class));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, FIRST_TRY))
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(AiGenerationFailure.NO_PROVIDER));
        verify(openAi, never()).generateReply(any());
        verify(anthropic, never()).generateReply(any());
        verify(gemini, never()).generateReply(any());
    }

    /**
     * 목적: 실패한 시도를 같은 요청 안에서 다음 서비스로 다시 보내지 않고, 서비스 상태에만 반영해 다음 시도가 판단하게 한다.
     * 방법: 실패를 서비스 상태에 기록하고 같은 실패를 그대로 던지며 다음 서비스는 호출하지 않는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("생성 실패는 서비스 상태에 기록하고 같은 요청을 다음 서비스로 다시 보내지 않는다")
    void recordsFailureWithoutFallingThrough() {
        var failure = new AiGenerationException(AiGenerationFailure.RATE_LIMITED, "한도", 429,
                Duration.ofSeconds(3), null);
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT)).willThrow(failure);

        assertThatThrownBy(() -> generators().generateReply(PROMPT, FIRST_TRY))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                        exception.getFailure(), exception.getProvider()))
                        .containsExactly(AiGenerationFailure.RATE_LIMITED, AiProvider.OPENAI));
        verify(circuits).recordFailure(AiProvider.OPENAI, AiGenerationFailure.RATE_LIMITED, Duration.ofSeconds(3));
        verify(anthropic, never()).generateReply(any());
    }

    @Test
    @DisplayName("정책 거절은 다른 서비스에 다시 묻지 않는다")
    void doesNotAskNextProviderAfterRefusal() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT))
                .willThrow(new AiGenerationException(AiGenerationFailure.REFUSED, "거절"));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, FIRST_TRY))
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(AiGenerationFailure.REFUSED));
        verify(anthropic, never()).generateReply(any());
        verify(gemini, never()).generateReply(any());
    }

    /**
     * 목적: 답변을 기다리는 사용자가 느린 서비스 때문에 오래 기다리지 않게, 느린 응답도 장애로 센다.
     * 방법: 기준보다 늦은 답변은 쓰되 서비스 상태에는 느린 응답으로 기록하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("질문 답변이 기준보다 늦으면 결과는 쓰고 서비스 상태에는 느린 응답으로 기록한다")
    void recordsSlowReplyButUsesResult() {
        given(circuits.openProviders()).willReturn(Set.of());
        willAnswer(invocation -> {
            Thread.sleep(20);
            return ANSWER;
        }).given(openAi).generateReply(PROMPT);

        var generated = new AiCommentGenerators(List.of(openAi, anthropic, gemini), circuits, registry,
                Duration.ofMillis(5)).generateReply(PROMPT, FIRST_TRY);

        assertThat(generated.result()).isEqualTo(ANSWER);
        verify(circuits).recordSlow(AiProvider.OPENAI);
        verify(circuits, never()).recordSuccess(any());
    }

    @Test
    @DisplayName("자동 댓글은 기다리는 사용자가 없어 늦어도 느린 응답으로 기록하지 않는다")
    void doesNotRecordSlowAutoComment() {
        given(circuits.openProviders()).willReturn(Set.of());
        willAnswer(invocation -> {
            Thread.sleep(20);
            return new AiAutoCommentDraft(1, "댓글");
        }).given(openAi).generateAutoComment(AUTO_COMMENT_PROMPT);

        new AiCommentGenerators(List.of(openAi, anthropic, gemini), circuits, registry, Duration.ofMillis(5))
                .generateAutoComment(AUTO_COMMENT_PROMPT, FIRST_TRY, draft -> draft);

        verify(circuits).recordSuccess(AiProvider.OPENAI);
        verify(circuits, never()).recordSlow(any());
    }

    /**
     * 목적: 같은 입력에 쓸 수 없는 출력이 반복될 때 다른 모델이면 풀릴 수 있는 작업을 실패로 넘기지 않는다.
     * 방법: 제공자마다 쌓인 모델 출력 실패 수에 따라 어느 서비스로 생성하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @ParameterizedTest(name = "모델 출력 실패 {0} → {1}")
    @CsvSource({
            "없음, OPENAI",
            "OPENAI=2, OPENAI",
            "OPENAI=3, ANTHROPIC",
            "OPENAI=3;ANTHROPIC=3, GEMINI",
            "ANTHROPIC=3, OPENAI"
    })
    @DisplayName("모델 출력 실패가 3번 난 서비스는 그 작업에서 건너뛰고 순서상 다음 서비스로 생성한다")
    void skipsProviderWithRepeatedUnusableOutput(String unusableOutputs, AiProvider expected) {
        given(circuits.openProviders()).willReturn(Set.of());
        lenient().when(openAi.generateReply(PROMPT)).thenReturn(ANSWER);
        lenient().when(anthropic.generateReply(PROMPT)).thenReturn(ANSWER);
        lenient().when(gemini.generateReply(PROMPT)).thenReturn(ANSWER);

        var generated = generators().generateReply(PROMPT, afterUnusableOutputs(unusableOutputs));

        assertThat(generated.origin().source().name()).isEqualTo(expected.name());
    }

    /**
     * 목적: 다른 서비스가 잠시 끊긴 탓에 아직 묻지 않은 서비스를 건너뛰어, 쓸 수 있던 서비스를 두고 실패로 끝나지 않게 한다.
     * 방법: 실패를 다 채운 서비스가 끊겨도 아직 기회가 남은 서비스로 순서대로 생성하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 서비스 장애 전환.
     */
    @Test
    @DisplayName("실패를 다 채운 서비스가 끊겨도 다음 차례의 서비스를 건너뛰지 않는다")
    void keepsTurnWhenExhaustedProviderIsOpen() {
        given(circuits.openProviders()).willReturn(EnumSet.of(AiProvider.OPENAI));
        given(anthropic.generateReply(PROMPT)).willReturn(ANSWER);

        var generated = generators().generateReply(PROMPT, afterUnusableOutputs("OPENAI=3"));

        assertThat(generated.origin().source().name()).isEqualTo(AiProvider.ANTHROPIC.name());
        verify(gemini, never()).generateReply(any());
    }

    @Test
    @DisplayName("키를 설정한 모든 서비스에서 모델 출력 실패가 3번씩 나면 호출하지 않고 모델 출력 실패로 끝낸다")
    void failsWithoutCallWhenEveryProviderGaveUnusableOutput() {
        given(openAi.isConfigured()).willReturn(false);

        assertThatThrownBy(() -> generators().generateReply(PROMPT, afterUnusableOutputs("ANTHROPIC=3;GEMINI=3")))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(exception.getFailure())
                        .isEqualTo(AiGenerationFailure.UNUSABLE_OUTPUT_ON_ALL_PROVIDERS));
        verify(openAi, never()).generateReply(any());
        verify(anthropic, never()).generateReply(any());
        verify(gemini, never()).generateReply(any());
    }

    @Test
    @DisplayName("기회가 남은 서비스가 모두 끊겨 있으면 모델 출력 실패가 아니라 쓸 수 있는 서비스가 없는 실패로 끝낸다")
    void failsAsNoProviderWhenRemainingProvidersAreOpen() {
        given(circuits.openProviders()).willReturn(EnumSet.of(AiProvider.ANTHROPIC, AiProvider.GEMINI));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, afterUnusableOutputs("OPENAI=3")))
                .isInstanceOfSatisfying(AiGenerationException.class,
                        exception -> assertThat(exception.getFailure()).isEqualTo(AiGenerationFailure.NO_PROVIDER));
        verify(openAi, never()).generateReply(any());
    }

    @Test
    @DisplayName("생성 실패에는 그 실패를 낸 서비스와 모델을 붙인다")
    void attributesFailureToProvider() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT))
                .willThrow(new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림"));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, FIRST_TRY))
                .isInstanceOfSatisfying(AiGenerationException.class, exception -> assertThat(List.of(
                        exception.getProvider(), exception.getModel()))
                        .containsExactly(AiProvider.OPENAI, "gpt-4.1-mini"));
    }

    @Test
    @DisplayName("생성 호출 시간을 종류·서비스·결과별 지표로 남긴다")
    void recordsGenerationDuration() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT)).willReturn(ANSWER);

        generators().generateReply(PROMPT, FIRST_TRY);

        assertThat(registry.get(AiCommentGenerators.GENERATION_DURATION)
                .tags("kind", "reply", "provider", "OPENAI", "result", "success")
                .timer().count()).isEqualTo(1);
    }

    @Test
    @DisplayName("생성 뒤 검증이 출력을 쓸 수 없다고 판단하면 그 서비스의 모델 출력 실패로 남긴다")
    void recordsValidationFailureAsProviderUnusableOutput() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateAutoComment(AUTO_COMMENT_PROMPT)).willReturn(new AiAutoCommentDraft(9, "댓글"));

        assertThatThrownBy(() -> generators().generateAutoComment(AUTO_COMMENT_PROMPT, FIRST_TRY, draft -> {
            throw new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "문장 번호가 범위 밖입니다");
        })).isInstanceOfSatisfying(AiGenerationException.class,
                exception -> assertThat(exception.getProvider()).isEqualTo(AiProvider.OPENAI));
        assertThat(registry.get(AiCommentGenerators.GENERATION_DURATION)
                .tags("kind", "auto_comment", "provider", "OPENAI", "result", "UNUSABLE_OUTPUT")
                .timer().count()).isEqualTo(1);
    }

    @ParameterizedTest(name = "이전 실패 {0} → 지표 {1}")
    @CsvSource({"OPENAI=1, 0", "OPENAI=2, 1", "ANTHROPIC=2, 0"})
    @DisplayName("한 작업에서 같은 서비스의 모델 출력 실패가 3번째가 되면 반복 실패 지표를 올린다")
    void countsRepeatedUnusableOutput(String unusableOutputs, double expected) {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT))
                .willThrow(new AiGenerationException(AiGenerationFailure.UNUSABLE_OUTPUT, "출력 상한에 잘림"));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, afterUnusableOutputs(unusableOutputs)))
                .isInstanceOf(AiGenerationException.class);

        assertThat(registry.counter(AiCommentGenerators.REPEATED_UNUSABLE_OUTPUTS, "kind", "reply",
                "provider", "OPENAI").count()).isEqualTo(expected);
    }

    @Test
    @DisplayName("거부된 요청은 종류·서비스·원인별 지표로 남긴다")
    void countsRejectedRequestByCause() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT))
                .willThrow(new AiGenerationException(AiGenerationFailure.INVALID_REQUEST, "요청 거부")
                        .rejectedBy(AiRequestRejection.of(404, "model_not_found", "")));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, FIRST_TRY))
                .isInstanceOf(AiGenerationException.class);

        assertThat(registry.counter(AiCommentGenerators.REJECTED_REQUESTS, "kind", "reply",
                "provider", "OPENAI", "cause", "CONFIGURATION").count()).isEqualTo(1);
    }

    @Test
    @DisplayName("모델 출력 실패가 아닌 실패는 반복 실패 지표에 세지 않는다")
    void doesNotCountOtherFailureAsRepeatedUnusableOutput() {
        given(circuits.openProviders()).willReturn(Set.of());
        given(openAi.generateReply(PROMPT))
                .willThrow(new AiGenerationException(AiGenerationFailure.PROVIDER_ERROR, "서버 오류"));

        assertThatThrownBy(() -> generators().generateReply(PROMPT, afterUnusableOutputs("OPENAI=2")))
                .isInstanceOf(AiGenerationException.class);

        assertThat(registry.find(AiCommentGenerators.REPEATED_UNUSABLE_OUTPUTS).counter()).isNull();
    }

    private static AiGenerationAttempts afterUnusableOutputs(String counts) {
        Map<AiProvider, Integer> parsed = new EnumMap<>(AiProvider.class);
        if (!"없음".equals(counts)) {
            for (String entry : counts.split(";")) {
                String[] parts = entry.split("=");
                parsed.put(AiProvider.valueOf(parts[0]), Integer.valueOf(parts[1]));
            }
        }
        return new AiGenerationAttempts(LocalDateTime.of(2026, 12, 21, 0, 0), 0, new AiUnusableOutputs(parsed));
    }

    private AiCommentGenerators generators() {
        return new AiCommentGenerators(List.of(openAi, anthropic, gemini), circuits, registry);
    }

    private void configure(AiCommentGenerator generator, AiProvider provider, String model) {
        lenient().when(generator.provider()).thenReturn(provider);
        lenient().when(generator.model()).thenReturn(model);
        lenient().when(generator.isConfigured()).thenReturn(true);
    }
}
