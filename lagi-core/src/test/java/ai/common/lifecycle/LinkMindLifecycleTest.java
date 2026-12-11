package ai.common.lifecycle;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LinkMindLifecycleTest {
    @TempDir
    Path tempDir;

    @AfterEach
    void reset() {
        System.clearProperty("linkmind.maintenance.file");
        LinkMindLifecycle.resetForTests();
    }

    @Test
    void maintenanceMarkerRejectsNewBusinessRequests() throws Exception {
        Path marker = tempDir.resolve("linkmind-maintenance.json");
        System.setProperty("linkmind.maintenance.file", marker.toString());

        assertTrue(LinkMindLifecycle.tryAcquireBusinessRequest());
        LinkMindLifecycle.releaseBusinessRequest();
        Files.write(marker, "{}".getBytes("UTF-8"));

        assertTrue(LinkMindLifecycle.isMaintenanceActive());
        assertFalse(LinkMindLifecycle.isBusinessWriteAllowed());
        assertFalse(LinkMindLifecycle.tryAcquireBusinessRequest());
    }

    @Test
    void shutdownWaitsForAcceptedRequestAndThenRejectsNewWork() throws Exception {
        assertTrue(LinkMindLifecycle.tryAcquireBusinessRequest());
        CompletableFuture<Void> waiter = CompletableFuture.runAsync(
                () -> LinkMindLifecycle.beginShutdownAndAwait(Duration.ofSeconds(2)));

        Thread.sleep(80L);
        assertFalse(waiter.isDone());
        assertFalse(LinkMindLifecycle.tryAcquireBusinessRequest());

        LinkMindLifecycle.releaseBusinessRequest();
        waiter.get(1, TimeUnit.SECONDS);
    }
}
