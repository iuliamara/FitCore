package com.fitcore.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("fitcore.database")
public record DatabaseProperties(
        String environment, String path, boolean initialize, boolean foreignKeys,
        int busyTimeoutMs, long connectionTimeoutMs, int poolSize,
        String journalMode, String synchronous) {
}
