package ai.utils;

import ai.common.utils.LRUCache;
import ai.utils.ApiKeyValidationResponse.LandingKeyState;

import java.util.concurrent.TimeUnit;
import java.util.function.Function;
import java.util.function.LongSupplier;

import static ai.utils.ApiKeyValidationResponse.LandingKeyState.ACTIVE;
import static ai.utils.ApiKeyValidationResponse.LandingKeyState.INACTIVE;

/** Keeps active SaaS keys on the fast path and rechecks disabled keys on demand. */
final class LandingKeyCache {
    private static final long INACTIVE_TTL_NANOS = TimeUnit.SECONDS.toNanos(10);

    private final LRUCache<String, Entry> entries = new LRUCache<>(1000);
    private final LongSupplier nanoTime;
    private final Function<String, LandingKeyState> validate;

    LandingKeyCache(LongSupplier nanoTime, Function<String, LandingKeyState> validate) {
        this.nanoTime = nanoTime;
        this.validate = validate;
    }

    LandingKeyState resolve(String key) {
        Entry cached = entries.get(key);
        if (cached == null) {
            return storeValidation(key, null, validate.apply(key));
        }
        if (cached.state == ACTIVE || nanoTime.getAsLong() - cached.writtenAt < INACTIVE_TTL_NANOS) {
            return cached.state;
        }

        // Only callers that saw this same expired entry wait for its refresh.
        synchronized (cached) {
            Entry current = entries.get(key);
            if (current != null && current != cached) {
                return current.state;
            }
            return storeValidation(key, cached, validate.apply(key));
        }
    }

    // Serialize only the compare-and-write with billing updates, never the SaaS request.
    private synchronized LandingKeyState storeValidation(String key, Entry cached, LandingKeyState state) {
        Entry current = entries.get(key);
        if (current != null && current != cached) {
            return current.state;
        }
        // A known disabled SaaS key must not fall through to BYOK on an inconclusive recheck.
        if (cached != null && state != ACTIVE) {
            state = INACTIVE;
        }
        if (state == ACTIVE || state == INACTIVE) {
            entries.put(key, new Entry(state, nanoTime.getAsLong()));
        }
        return state;
    }

    synchronized void markInactive(String key) {
        entries.put(key, new Entry(INACTIVE, nanoTime.getAsLong()));
    }

    private static final class Entry {
        final LandingKeyState state;
        final long writtenAt;

        Entry(LandingKeyState state, long writtenAt) {
            this.state = state;
            this.writtenAt = writtenAt;
        }
    }
}
