package com.mapleopt.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String nexonApiKey,
        String nexonBaseUrl,
        String adminToken,
        String corsOrigins,
        int cacheMinutes,
        int cacheRetentionDays
) {
}
