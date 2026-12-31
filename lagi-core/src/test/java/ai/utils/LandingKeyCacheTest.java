package ai.utils;

import ai.utils.ApiKeyValidationResponse.LandingKeyState;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

import static ai.utils.ApiKeyValidationResponse.LandingKeyState.ACTIVE;
import static ai.utils.ApiKeyValidationResponse.LandingKeyState.INACTIVE;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LandingKeyCacheTest {
    private final AtomicLong now = new AtomicLong();
    private LandingKeyState saas = ACTIVE;
    private final LandingKeyCache cache = new LandingKeyCache(now::get, key -> saas);

    @Test
    void billingBlockExpiresTenSecondsAfterWriteEvenWithInterveningRequests() {
        assertEquals(ACTIVE, cache.resolve("original"));
        cache.markInactive("original");

        now.set(TimeUnit.SECONDS.toNanos(10) - 1);
        assertEquals(INACTIVE, cache.resolve("original"));
        now.incrementAndGet();
        assertEquals(ACTIVE, cache.resolve("original"));
    }

    @Test
    void onlyExplicitSuccessCanReenableAKnownDisabledSaasKey() {
        saas = INACTIVE;
        assertEquals(INACTIVE, cache.resolve("original"));

        for (LandingKeyState result : new LandingKeyState[]{
                INACTIVE, LandingKeyState.UNKNOWN, LandingKeyState.NOT_FOUND}) {
            saas = result;
            now.addAndGet(TimeUnit.SECONDS.toNanos(10));
            assertEquals(INACTIVE, cache.resolve("original"));
            saas = ACTIVE;
            assertEquals(INACTIVE, cache.resolve("original"));
        }
        now.addAndGet(TimeUnit.SECONDS.toNanos(10));
        assertEquals(ACTIVE, cache.resolve("original"));
    }

    @Test
    void billingBlockWinsOverAnOlderValidationStillInFlight() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CompletableFuture<LandingKeyState> response = new CompletableFuture<>();
        LandingKeyCache keys = new LandingKeyCache(now::get, key -> {
            started.countDown();
            return response.join();
        });
        keys.markInactive("original");
        now.set(TimeUnit.SECONDS.toNanos(10));
        CompletableFuture<LandingKeyState> refresh =
                CompletableFuture.supplyAsync(() -> keys.resolve("original"));
        try {
            assertTrue(started.await(3, TimeUnit.SECONDS));
            keys.markInactive("original");
        } finally {
            response.complete(ACTIVE);
        }
        assertEquals(INACTIVE, refresh.get(3, TimeUnit.SECONDS));
        assertEquals(INACTIVE, keys.resolve("original"));
    }

    @Test
    void simultaneousRetriesShareOneSaasRecheckWithoutBlockingOtherKeys() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch duplicate = new CountDownLatch(2);
        CompletableFuture<LandingKeyState> response = new CompletableFuture<>();
        LandingKeyCache keys = new LandingKeyCache(now::get, key -> {
            if ("other".equals(key)) {
                return ACTIVE;
            }
            started.countDown();
            duplicate.countDown();
            return response.join();
        });
        keys.markInactive("original");
        now.set(TimeUnit.SECONDS.toNanos(10));
        ExecutorService pool = Executors.newFixedThreadPool(3);
        try {
            Future<LandingKeyState> first = pool.submit(() -> keys.resolve("original"));
            assertTrue(started.await(3, TimeUnit.SECONDS));
            Future<LandingKeyState> second = pool.submit(() -> keys.resolve("original"));
            assertEquals(ACTIVE, pool.submit(() -> keys.resolve("other")).get(3, TimeUnit.SECONDS));
            assertFalse(duplicate.await(200, TimeUnit.MILLISECONDS));
            response.complete(ACTIVE);
            assertEquals(ACTIVE, first.get(3, TimeUnit.SECONDS));
            assertEquals(ACTIVE, second.get(3, TimeUnit.SECONDS));
            assertEquals(1L, duplicate.getCount(), "Only one SaaS request for the expired key");
        } finally {
            response.complete(INACTIVE);
            pool.shutdownNow();
        }
    }

    @Test
    void activeKeysStayActiveUntilBillingReportsADisable() {
        assertEquals(ACTIVE, cache.resolve("original"));
        saas = INACTIVE;
        now.set(TimeUnit.DAYS.toNanos(1));
        assertEquals(ACTIVE, cache.resolve("original"));

        cache.markInactive("original");
        assertEquals(INACTIVE, cache.resolve("original"));
    }

    @Test
    void firstLookupStillDistinguishesUnknownAndNonSaasKeys() {
        saas = LandingKeyState.UNKNOWN;
        assertEquals(LandingKeyState.UNKNOWN, cache.resolve("unseen"));
        saas = LandingKeyState.NOT_FOUND;
        assertEquals(LandingKeyState.NOT_FOUND, cache.resolve("unseen"));
        saas = ACTIVE;
        assertEquals(ACTIVE, cache.resolve("unseen"));
    }
}
