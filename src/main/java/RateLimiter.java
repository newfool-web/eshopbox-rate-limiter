import java.time.Instant;
import java.util.Objects;
import java.util.function.LongSupplier;

public final class RateLimiter {
    private final int maxRequests;
    private final LongSupplier epochSeconds;
    private int requestCount;
    private long currentSecond = Long.MIN_VALUE;

    public RateLimiter(int maxRequests) {
        this(maxRequests, () -> Instant.now().getEpochSecond());
    }

    RateLimiter(int maxRequests, LongSupplier epochSeconds) {
        if (maxRequests <= 0) {
            throw new IllegalArgumentException("maxRequests must be positive");
        }
        this.maxRequests = maxRequests;
        this.epochSeconds = Objects.requireNonNull(epochSeconds);
    }

    public synchronized boolean allowRequest() {
        long observedSecond = epochSeconds.getAsLong();
        // Keep the current window if the system clock moves backward.
        if (observedSecond > currentSecond) {
            currentSecond = observedSecond;
            requestCount = 0;
        }

        if (requestCount >= maxRequests) {
            return false;
        }

        requestCount++;
        return true;
    }
}
