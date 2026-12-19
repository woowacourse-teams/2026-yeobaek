package yeobaek.backend.ai.service;

import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.Semaphore;
import java.util.function.Consumer;
import java.util.function.Supplier;

final class AiGenerationDispatcher implements AutoCloseable {

    private static final int MIN_CONCURRENCY = 1;

    private final Semaphore slots;
    private final ExecutorService executor;

    private AiGenerationDispatcher(int concurrency, ExecutorService executor) {
        this.slots = new Semaphore(concurrency);
        this.executor = executor;
    }

    static AiGenerationDispatcher create(String threadNamePrefix, int concurrency) {
        if (concurrency < MIN_CONCURRENCY) {
            throw new IllegalArgumentException("AI 생성 동시 처리 수는 1 이상이어야 합니다.");
        }
        return new AiGenerationDispatcher(concurrency,
                Executors.newFixedThreadPool(concurrency, Thread.ofPlatform().name(threadNamePrefix, 0).factory()));
    }

    <T> void dispatch(Supplier<Optional<T>> claim, Consumer<T> process) {
        while (slots.tryAcquire()) {
            Optional<T> work = claimHoldingSlot(claim);
            if (work.isEmpty()) {
                slots.release();
                return;
            }
            submit(work.orElseThrow(), process);
        }
    }

    private <T> Optional<T> claimHoldingSlot(Supplier<Optional<T>> claim) {
        try {
            return claim.get();
        } catch (RuntimeException exception) {
            slots.release();
            throw exception;
        }
    }

    private <T> void submit(T work, Consumer<T> process) {
        try {
            executor.execute(() -> {
                try {
                    process.accept(work);
                } finally {
                    slots.release();
                }
            });
        } catch (RejectedExecutionException exception) {
            slots.release();
            throw exception;
        }
    }

    @Override
    public void close() {
        executor.close();
    }
}
