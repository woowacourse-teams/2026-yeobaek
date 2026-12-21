package yeobaek.backend.ai.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.Mockito.mock;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import yeobaek.backend.ai.domain.AiGenerationAttempts;
import yeobaek.backend.ai.domain.AiUnusableOutputs;
import yeobaek.backend.book.domain.vo.PassageRange;

class AiGenerationDispatcherTest {

    private static final long WAIT_SECONDS = 5;

    /**
     * 목적: 외부 AI 응답을 기다리는 생성이 있어도 다른 작업을 생성하되, 동시 호출 수는 설정한 상한을 넘지 않게 한다.
     * 방법: 생성이 끝나지 않는 동안 꺼낼 작업이 계속 있을 때, 상한만큼만 꺼내 동시에 실행하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 동시 처리.
     */
    @Test
    @DisplayName("동시 처리 수만큼만 작업을 꺼내 동시에 생성하고, 자리가 차면 더 꺼내지 않는다")
    void claimsOnlyUpToConcurrency() throws InterruptedException {
        var claims = new AtomicInteger();
        var generation = new BlockingGeneration();
        Supplier<Optional<Integer>> claim = () -> Optional.of(claims.incrementAndGet());
        try (var dispatcher = AiGenerationDispatcher.create("test-generation-", 2, claim, generation::run)) {
            dispatcher.dispatch();
            assertThat(generation.awaitStarted(2)).isTrue();
            dispatcher.dispatch();

            assertThat(List.of(claims.get(), generation.runningCount())).containsExactly(2, 2);
            generation.finishAll();
        }
    }

    @Test
    @DisplayName("생성이 끝나 자리가 나면 그만큼 다시 꺼낸다")
    void claimsAgainWhenGenerationFinishes() throws InterruptedException {
        var claims = new AtomicInteger();
        var generation = new BlockingGeneration();
        Supplier<Optional<Integer>> claim = () -> Optional.of(claims.incrementAndGet());
        try (var dispatcher = AiGenerationDispatcher.create("test-generation-", 2, claim, generation::run)) {
            dispatcher.dispatch();
            assertThat(generation.awaitStarted(2)).isTrue();

            generation.finishOne();
            dispatchUntil(() -> claims.get() > 2, dispatcher::dispatch);

            assertThat(generation.awaitStarted(1)).isTrue();
            assertThat(List.of(claims.get(), generation.runningCount())).containsExactly(3, 2);
            generation.finishAll();
        }
    }

    /**
     * 목적: 자동 댓글이 몰려 생성 자리를 모두 차지해도 질문 답변 생성은 그 자리를 기다리지 않게 한다.
     * 방법: 자동 댓글 생성 자리가 모두 찬 동안 답변 작업을 꺼내 생성하는지 확인한다.
     * 근거: backend/docs/비기능_요구사항.md의 AI 생성 동시 처리.
     */
    @Test
    @DisplayName("자동 댓글 생성 자리가 모두 차도 답변 생성은 따로 진행된다")
    void replyGenerationDoesNotWaitForAutoCommentSlots() throws InterruptedException {
        var autoComments = new BlockingGeneration();
        var autoCommentJobs = mock(AiAutoCommentJobs.class);
        var autoCommentProcessor = mock(AiAutoCommentJobProcessor.class);
        given(autoCommentJobs.claimPendingJob()).willReturn(Optional.of(autoCommentWork())).willReturn(Optional.empty());
        willAnswer(invocation -> {
            autoComments.run(invocation.getArgument(0));
            return null;
        }).given(autoCommentProcessor).process(autoCommentWork());

        var replyGenerated = new CountDownLatch(1);
        var replyJobs = mock(AiReplyJobs.class);
        var replyProcessor = mock(AiReplyJobProcessor.class);
        given(replyJobs.claimPendingJob()).willReturn(Optional.of(replyWork())).willReturn(Optional.empty());
        willAnswer(invocation -> {
            replyGenerated.countDown();
            return null;
        }).given(replyProcessor).process(replyWork());

        try (var autoCommentDispatcher = new AiAutoCommentScheduling()
                .aiAutoCommentDispatcher(autoCommentJobs, autoCommentProcessor, 1);
             var replyDispatcher = new AiReplyScheduling().aiReplyDispatcher(replyJobs, replyProcessor, 1)) {
            autoCommentDispatcher.dispatch();
            assertThat(autoComments.awaitStarted(1)).isTrue();

            replyDispatcher.dispatch();

            assertThat(replyGenerated.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            autoComments.finishAll();
        }
    }

    @Test
    @DisplayName("꺼낼 작업이 없거나 꺼내다 실패해도 생성 자리를 돌려준다")
    void returnsSlotWhenNothingIsClaimed() {
        var claims = new AtomicInteger();
        int failingClaim = 2;
        Supplier<Optional<Integer>> claim = () -> {
            if (claims.incrementAndGet() == failingClaim) {
                throw new IllegalStateException("연결 실패");
            }
            return Optional.empty();
        };
        try (var dispatcher = AiGenerationDispatcher.create("test-generation-", 1, claim, work -> { })) {
            dispatcher.dispatch();
            assertThatThrownBy(dispatcher::dispatch).isInstanceOf(IllegalStateException.class);
            dispatcher.dispatch();

            assertThat(claims).hasValue(3);
        }
    }

    @Test
    @DisplayName("생성 중 예외가 나도 생성 자리를 돌려준다")
    void returnsSlotWhenGenerationFails() throws InterruptedException {
        var failed = new CountDownLatch(1);
        var generated = new CountDownLatch(1);
        var claims = new AtomicInteger();
        Supplier<Optional<Integer>> claim = () -> Optional.of(claims.incrementAndGet());
        try (var dispatcher = AiGenerationDispatcher.<Integer>create("test-generation-", 1, claim, work -> {
            if (failed.getCount() > 0) {
                failed.countDown();
                throw new IllegalStateException("생성 실패");
            }
            generated.countDown();
        })) {
            dispatcher.dispatch();
            assertThat(failed.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

            dispatchUntil(() -> generated.getCount() == 0, dispatcher::dispatch);

            assertThat(generated.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
        }
    }

    @Test
    @DisplayName("종료할 때 진행 중인 생성이 끝나기를 기다린다")
    void closeWaitsForRunningGeneration() throws InterruptedException {
        var generation = new BlockingGeneration();
        var closed = new CountDownLatch(1);
        try (var dispatcher = AiGenerationDispatcher.create("test-generation-", 1, oneJob(), generation::run)) {
            dispatcher.dispatch();
            assertThat(generation.awaitStarted(1)).isTrue();

            Thread.ofPlatform().start(() -> {
                dispatcher.close();
                closed.countDown();
            });

            assertThat(closed.await(200, TimeUnit.MILLISECONDS)).isFalse();
            generation.finishAll();
            assertThat(closed.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
            assertThat(generation.awaitFinished(1)).isTrue();
        }
    }

    private Supplier<Optional<Integer>> oneJob() {
        var claimed = new AtomicInteger();
        return () -> claimed.getAndIncrement() == 0 ? Optional.of(1) : Optional.empty();
    }

    private AiAutoCommentJobs.Work autoCommentWork() {
        return new AiAutoCommentJobs.Work(1L, 1, 2L, new PassageRange(1, 2),
                new AiGenerationAttempts(LocalDateTime.of(2026, 12, 19, 0, 0), 0, AiUnusableOutputs.NONE));
    }

    private AiReplyJobs.Work replyWork() {
        return new AiReplyJobs.Work(1L, 1, 2L, 3L,
                new AiGenerationAttempts(LocalDateTime.of(2026, 12, 19, 0, 0), 0, AiUnusableOutputs.NONE));
    }

    // 생성 스레드가 자리를 돌려주는 시점은 테스트에서 관찰할 수 없어, 자리가 날 때까지 폴러처럼 반복해 꺼낸다.
    private void dispatchUntil(BooleanSupplier done, Runnable dispatch) throws InterruptedException {
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(WAIT_SECONDS);
        while (!done.getAsBoolean() && System.nanoTime() < deadline) {
            dispatch.run();
            TimeUnit.MILLISECONDS.sleep(10);
        }
    }

    private static final class BlockingGeneration {

        private final AtomicInteger running = new AtomicInteger();
        private final Semaphore started = new Semaphore(0);
        private final Semaphore finished = new Semaphore(0);
        private final Semaphore release = new Semaphore(0);

        void run(Object work) {
            running.incrementAndGet();
            started.release();
            try {
                release.acquire();
            } catch (InterruptedException exception) {
                Thread.currentThread().interrupt();
            } finally {
                running.decrementAndGet();
                finished.release();
            }
        }

        boolean awaitStarted(int count) throws InterruptedException {
            return started.tryAcquire(count, WAIT_SECONDS, TimeUnit.SECONDS);
        }

        boolean awaitFinished(int count) throws InterruptedException {
            return finished.tryAcquire(count, WAIT_SECONDS, TimeUnit.SECONDS);
        }

        int runningCount() {
            return running.get();
        }

        void finishOne() {
            release.release();
        }

        void finishAll() {
            release.release(Integer.MAX_VALUE / 2);
        }
    }
}
