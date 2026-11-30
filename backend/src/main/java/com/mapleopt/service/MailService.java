package com.mapleopt.service;

import com.mapleopt.config.AppProperties;
import com.mapleopt.config.MailProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.stereotype.Service;

/** SMTP 설정이 있을 때만 메일을 보낸다. 없으면 enabled() = false. */
@Service
public class MailService {

    private static final Logger log = LoggerFactory.getLogger(MailService.class);
    private final MailProperties props;
    private final AppProperties app;
    private final JavaMailSenderImpl sender;

    public MailService(MailProperties props, AppProperties app) {
        this.props = props;
        this.app = app;
        if (props.host() != null && !props.host().isBlank()) {
            JavaMailSenderImpl s = new JavaMailSenderImpl();
            s.setHost(props.host());
            s.setPort(props.port() == null ? 587 : props.port());
            s.setUsername(props.username());
            s.setPassword(props.password());
            s.setDefaultEncoding("UTF-8");
            s.getJavaMailProperties().put("mail.smtp.auth", "true");
            s.getJavaMailProperties().put("mail.smtp.starttls.enable", "true");
            s.getJavaMailProperties().put("mail.smtp.connectiontimeout", "10000");
            s.getJavaMailProperties().put("mail.smtp.timeout", "10000");
            this.sender = s;
        } else {
            this.sender = null;
        }
    }

    public boolean enabled() {
        return sender != null;
    }

    /** 사이트 주소: PUBLIC_BASE_URL, 없으면 CORS_ORIGINS 첫 번째 값. */
    public String baseUrl() {
        String b = props.publicBaseUrl();
        if (b == null || b.isBlank()) {
            String c = app.corsOrigins() == null ? "" : app.corsOrigins().split(",")[0].trim();
            b = c;
        }
        return b.endsWith("/") ? b.substring(0, b.length() - 1) : b;
    }

    public boolean send(String to, String subject, String text) {
        if (sender == null || to == null || to.isBlank()) return false;
        try {
            SimpleMailMessage m = new SimpleMailMessage();
            String from = props.from() == null || props.from().isBlank() ? props.username() : props.from();
            m.setFrom(from);
            m.setTo(to);
            m.setSubject(subject);
            m.setText(text);
            sender.send(m);
            return true;
        } catch (Exception e) {
            log.warn("메일 발송 실패 ({}): {}", to, e.getMessage());
            return false;
        }
    }
}
