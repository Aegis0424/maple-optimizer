package com.mapleopt.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 광휘 알림 메일(SMTP). host가 비어 있으면 메일 없이 사이트 안에서만 알림을 보여준다. */
@ConfigurationProperties(prefix = "mail")
public record MailProperties(String host, Integer port, String username, String password, String from,
                             String publicBaseUrl) {
}
