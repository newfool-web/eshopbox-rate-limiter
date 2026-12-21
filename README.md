# Eshopbox Rate Limiter

## Problem

Eshopbox workers send inventory updates to external sales channels. Several workers can call the same API at once, so they share a rate limiter to stay within that API's per-second limit.

## Approach

A fixed window counter only needs the current epoch second and the number of requests accepted in that second. The first request that arrives in a later second resets the count.

With a limit of 3, the first three requests in second 100 are allowed and the fourth is rejected. A request in second 101 can use the new window's quota.

## Thread Safety

If two threads see four accepted requests with a limit of five, both could take the last slot. Checking and incrementing the counter must happen together so the second thread sees the first thread's update.

The `synchronized` method lets only one thread at a time make that decision on a shared instance. It also reads the clock and resets the counter under the same lock, so a reset cannot overwrite a count another thread just updated.

## Usage

Create one limiter and share it among the workers that use the same API limit.

```java
RateLimiter limiter = new RateLimiter(5);

if (limiter.allowRequest()) {
    // Proceed with the API request
} else {
    // Rate limit reached
}
```

## Running Tests

Use JDK 17 or newer and Maven.

```bash
mvn clean test
```

The concurrent tests release workers together against one limiter with a controlled clock. They check that exactly 10 of 100 requests are accepted, that only one worker takes the last slot, and that a new second gets a fresh quota.

## Complexity

Each request takes O(1) time, excluding the wait for the lock. The limiter uses O(1) space.

## Assumptions and Limitations

- Windows are fixed to epoch seconds. A rolling one-second interval that crosses a boundary can contain up to `2N` accepted requests.
- The limit applies to threads sharing one instance in one JVM. A shared limit across servers requires coordination between those servers.
- Once a window is full, `allowRequest()` returns `false` as soon as it acquires the lock. The caller handles any queuing or retries.
- If the clock moves backward, the limiter keeps the current count until it sees a second later than the tracked second. This can delay the next reset.
