package com.tomato.order_dispatch_live_tracking.api;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ApiRateLimitServiceIntegrationTest {
    @Autowired
    private ApiRateLimitService rateLimitService;

    @Test
    void enforcesSharedLimitAcrossParallelRequests() throws Exception {
        int allowedRequests = 4;
        int totalRequests = 16;
        UUID actorId = UUID.randomUUID();
        CountDownLatch start = new CountDownLatch(1);
        var executor = Executors.newFixedThreadPool(totalRequests);
        try {
            List<java.util.concurrent.Future<Boolean>> results =
                java.util.stream.IntStream.range(0, totalRequests)
                    .mapToObj(ignored -> executor.submit(() -> {
                        start.await();
                        try {
                            rateLimitService.check("test-order-create", actorId, allowedRequests, 60);
                            return true;
                        } catch (RateLimitExceededException exception) {
                            assertThat(exception.getRetryAfterSeconds()).isPositive();
                            return false;
                        }
                    }))
                    .toList();
            start.countDown();

            long accepted = results.stream()
                .filter(result -> {
                    try {
                        return result.get();
                    } catch (Exception exception) {
                        throw new AssertionError(exception);
                    }
                })
                .count();
            assertThat(accepted).isEqualTo(allowedRequests);
        } finally {
            start.countDown();
            executor.shutdownNow();
        }
    }
}
