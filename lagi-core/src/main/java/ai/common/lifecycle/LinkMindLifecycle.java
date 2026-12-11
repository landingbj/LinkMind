package ai.common.lifecycle;

import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Process-wide gate used by the box updater to quiesce LinkMind safely.
 * The update controller mounts its maintenance marker read-only; no process in
 * the container is allowed to create, delete, or modify that marker.
 */
public final class LinkMindLifecycle {
    public static final String MAINTENANCE_FILE_ENV = "LINKMIND_MAINTENANCE_FILE";
    private static final String MAINTENANCE_FILE_PROPERTY = "linkmind.maintenance.file";
    private static final AtomicBoolean shuttingDown = new AtomicBoolean(false);
    private static final AtomicInteger activeBusinessRequests = new AtomicInteger(0);
    private static final Object monitor = new Object();

    private LinkMindLifecycle() {
    }

    public static boolean isMaintenanceActive() {
        String configured = System.getProperty(MAINTENANCE_FILE_PROPERTY);
        if (isBlank(configured)) {
            configured = System.getenv(MAINTENANCE_FILE_ENV);
        }
        if (isBlank(configured)) {
            return false;
        }
        try {
            Path marker = Paths.get(configured.trim());
            return Files.exists(marker);
        } catch (RuntimeException ignored) {
            // A malformed optional path must not take the node down.
            return false;
        }
    }

    public static boolean isBusinessWriteAllowed() {
        return !shuttingDown.get() && !isMaintenanceActive();
    }

    /** Acquires one business request slot, rejecting new work in maintenance. */
    public static boolean tryAcquireBusinessRequest() {
        synchronized (monitor) {
            if (!isBusinessWriteAllowed()) {
                return false;
            }
            activeBusinessRequests.incrementAndGet();
            return true;
        }
    }

    public static void releaseBusinessRequest() {
        synchronized (monitor) {
            int remaining = activeBusinessRequests.decrementAndGet();
            if (remaining < 0) {
                activeBusinessRequests.set(0);
            }
            monitor.notifyAll();
        }
    }

    public static int activeBusinessRequests() {
        return activeBusinessRequests.get();
    }

    /** Rejects new business work and waits for accepted requests to finish. */
    public static void beginShutdownAndAwait(Duration timeout) {
        shuttingDown.set(true);
        long deadline = System.nanoTime() + Math.max(0L, timeout.toNanos());
        synchronized (monitor) {
            while (activeBusinessRequests.get() > 0) {
                long remaining = deadline - System.nanoTime();
                if (remaining <= 0L) {
                    return;
                }
                try {
                    long millis = Math.max(1L, remaining / 1_000_000L);
                    monitor.wait(millis);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    return;
                }
            }
        }
    }

    static void resetForTests() {
        shuttingDown.set(false);
        activeBusinessRequests.set(0);
    }

    private static boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }
}
