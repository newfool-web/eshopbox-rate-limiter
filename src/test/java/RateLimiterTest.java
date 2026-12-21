import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

@Timeout(30)
class RateLimiterTest {
    @Test
    void allowsRequestsBelowTheLimit() {
        RateLimiter limiter = new RateLimiter(3, () -> 100);

        assertTrue(limiter.allowRequest());
        assertTrue(limiter.allowRequest());
    }

    @Test
    void allowsTheRequestThatReachesTheLimit() {
        RateLimiter limiter = new RateLimiter(3, () -> 100);

        assertTrue(limiter.allowRequest());
        assertTrue(limiter.allowRequest());
        assertTrue(limiter.allowRequest());
    }

    @Test
    void rejectsRequestsAfterTheLimitIsReached() {
        RateLimiter limiter = new RateLimiter(1, () -> 100);

        assertTrue(limiter.allowRequest());
        assertFalse(limiter.allowRequest());
        assertFalse(limiter.allowRequest());
    }

    @Test
    void allowsRequestsAgainInTheNextSecond() {
        AtomicLong epochSecond = new AtomicLong(100);
        RateLimiter limiter = new RateLimiter(1, epochSecond::get);

        assertTrue(limiter.allowRequest());
        assertFalse(limiter.allowRequest());

        epochSecond.incrementAndGet();

        assertTrue(limiter.allowRequest());
        assertFalse(limiter.allowRequest());
    }

    @Test
    void rejectsNonPositiveLimits() {
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(0));
        assertThrows(IllegalArgumentException.class, () -> new RateLimiter(-1));
    }

    @Test
    void keepsTheCurrentCountWhenTheClockMovesBackward() {
        AtomicLong epochSecond = new AtomicLong(100);
        RateLimiter limiter = new RateLimiter(2, epochSecond::get);

        assertTrue(limiter.allowRequest());

        epochSecond.set(99);
        assertTrue(limiter.allowRequest());
        assertFalse(limiter.allowRequest());

        epochSecond.set(100);
        assertFalse(limiter.allowRequest());

        epochSecond.set(101);
        assertTrue(limiter.allowRequest());
    }

    @Test
    void allowsExactlyTheLimitUnderConcurrentAccess() throws Exception {
        RateLimiter limiter = new RateLimiter(10, () -> 100);

        assertEquals(10, countAllowedRequests(limiter, 100));
    }

    @Test
    void allowsOnlyOneConcurrentRequestWhenOneSlotRemains() throws Exception {
        RateLimiter limiter = new RateLimiter(5, () -> 100);
        for (int request = 0; request < 4; request++) {
            assertTrue(limiter.allowRequest());
        }

        assertEquals(1, countAllowedRequests(limiter, 20));
    }

    @Test
    void allowsExactlyTheLimitWhenConcurrentRequestsStartInANewSecond() throws Exception {
        AtomicLong epochSecond = new AtomicLong(100);
        RateLimiter limiter = new RateLimiter(2, epochSecond::get);
        assertTrue(limiter.allowRequest());
        assertTrue(limiter.allowRequest());
        assertFalse(limiter.allowRequest());

        epochSecond.incrementAndGet();

        assertEquals(2, countAllowedRequests(limiter, 20));
    }

    private static int countAllowedRequests(RateLimiter limiter, int attempts) throws Exception {
        CountDownLatch ready = new CountDownLatch(attempts);
        CountDownLatch start = new CountDownLatch(1);
        ExecutorService executor = Executors.newFixedThreadPool(attempts, task -> {
            Thread worker = new Thread(task);
            worker.setDaemon(true);
            return worker;
        });

        try {
            List<Future<Boolean>> results = new ArrayList<>(attempts);
            for (int attempt = 0; attempt < attempts; attempt++) {
                results.add(executor.submit(() -> {
                    ready.countDown();
                    start.await();
                    return limiter.allowRequest();
                }));
            }

            assertTrue(ready.await(10, TimeUnit.SECONDS), "Workers did not get ready in time");
            start.countDown();

            int allowedRequests = 0;
            for (Future<Boolean> result : results) {
                if (result.get(10, TimeUnit.SECONDS)) {
                    allowedRequests++;
                }
            }
            return allowedRequests;
        } finally {
            executor.shutdownNow();
            assertTrue(executor.awaitTermination(5, TimeUnit.SECONDS), "Workers did not shut down in time");
        }
    }
}
