package com.tomato.order_dispatch_live_tracking.api;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.UUID;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

/** PostgreSQL-backed fixed-window limits that are shared by every app instance. */
@Service
public class ApiRateLimitService {
    private static final String CONSUME_REQUEST_SQL = """
        INSERT INTO api_rate_limit_windows (bucket_key, window_started_at, request_count)
        VALUES (
            ?,
            to_timestamp(floor(extract(epoch FROM clock_timestamp()) / ?) * ?),
            1
        )
        ON CONFLICT (bucket_key, window_started_at)
        DO UPDATE SET request_count = api_rate_limit_windows.request_count + 1
        RETURNING request_count, window_started_at
        """;

    private final JdbcTemplate jdbcTemplate;

    public ApiRateLimitService(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public void check(String action, UUID actorId, int maximumRequests, int windowSeconds) {
        if (maximumRequests < 1 || windowSeconds < 1) {
            throw new IllegalArgumentException("Rate limit settings must be positive");
        }
        String bucketKey = action + ":" + actorId;
        RateWindow window = jdbcTemplate.queryForObject(
            CONSUME_REQUEST_SQL,
            (resultSet, rowNumber) -> new RateWindow(
                resultSet.getInt("request_count"),
                resultSet.getTimestamp("window_started_at").toInstant()
            ),
            bucketKey,
            windowSeconds,
            windowSeconds
        );
        if (window == null) {
            throw new IllegalStateException("Rate limit database did not return a window");
        }
        if (window.requestCount() > maximumRequests) {
            long retryAfter = Math.max(
                1,
                window.windowStartedAt().plusSeconds(windowSeconds).getEpochSecond()
                    - Instant.now().getEpochSecond()
            );
            throw new RateLimitExceededException(retryAfter);
        }
    }

    @Scheduled(fixedDelayString = "${app.rate-limit.cleanup-interval-ms:600000}")
    public void deleteExpiredWindows() {
        jdbcTemplate.update("""
            DELETE FROM api_rate_limit_windows
            WHERE window_started_at < clock_timestamp() - INTERVAL '2 hours'
            """);
    }

    private record RateWindow(int requestCount, Instant windowStartedAt) {
    }
}
