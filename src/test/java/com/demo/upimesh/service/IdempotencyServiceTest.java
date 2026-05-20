package com.demo.upimesh.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests for IdempotencyService.
 * No Spring context needed — the service is a plain ConcurrentHashMap wrapper.
 */
class IdempotencyServiceTest {

    private IdempotencyService idempotency;

    @BeforeEach
    void setUp() {
        idempotency = new IdempotencyService();
    }

    @Test
    @DisplayName("First claim on a new hash returns true")
    void firstClaimReturnsTrue() {
        assertThat(idempotency.claim("abc123")).isTrue();
    }

    @Test
    @DisplayName("Second claim on same hash returns false (duplicate)")
    void secondClaimReturnsFalse() {
        idempotency.claim("abc123");
        assertThat(idempotency.claim("abc123")).isFalse();
    }

    @Test
    @DisplayName("Different hashes are independent claims")
    void differentHashesAreIndependent() {
        assertThat(idempotency.claim("hash-A")).isTrue();
        assertThat(idempotency.claim("hash-B")).isTrue();
    }

    @Test
    @DisplayName("Cache size grows with unique claims")
    void sizeTracksUniqueClaims() {
        idempotency.claim("h1");
        idempotency.claim("h2");
        idempotency.claim("h2"); // duplicate — should not increase size
        assertThat(idempotency.size()).isEqualTo(2);
    }

    @Test
    @DisplayName("clear() resets state so hashes can be re-claimed")
    void clearResetsState() {
        idempotency.claim("abc");
        idempotency.clear();
        assertThat(idempotency.claim("abc")).isTrue(); // should work again after clear
        assertThat(idempotency.size()).isEqualTo(1);
    }

    @Test
    @DisplayName("Concurrent claims: exactly one thread wins for the same hash")
    void concurrentClaimsExactlyOneWins() throws InterruptedException {
        int threadCount = 50;
        String sharedHash = "contested-hash";
        AtomicInteger successCount = new AtomicInteger(0);
        CountDownLatch latch = new CountDownLatch(threadCount);
        ExecutorService pool = Executors.newFixedThreadPool(threadCount);

        for (int i = 0; i < threadCount; i++) {
            pool.submit(() -> {
                if (idempotency.claim(sharedHash)) {
                    successCount.incrementAndGet();
                }
                latch.countDown();
            });
        }

        latch.await();
        pool.shutdown();

        assertThat(successCount.get())
                .as("Exactly one concurrent claim should succeed")
                .isEqualTo(1);
    }
}
