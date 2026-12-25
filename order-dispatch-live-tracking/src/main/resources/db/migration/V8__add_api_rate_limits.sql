CREATE TABLE api_rate_limit_windows (
    bucket_key VARCHAR(120) NOT NULL,
    window_started_at TIMESTAMP WITH TIME ZONE NOT NULL,
    request_count INTEGER NOT NULL,
    PRIMARY KEY (bucket_key, window_started_at)
);

CREATE INDEX ix_api_rate_limit_windows_started
    ON api_rate_limit_windows (window_started_at);
