package com.saavan.server.spring.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);

    private final JdbcTemplate jdbc;

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // Never pass OTP values, tokens or passwords in detail.
    public void log(String phone, String event, String detail, String ip) {
        try {
            String safeDetail = detail == null ? null : detail.substring(0, Math.min(detail.length(), 500));
            String safeIp = ip == null ? null : ip.substring(0, Math.min(ip.length(), 64));
            jdbc.update(
                "INSERT INTO audit_logs (phone, event, detail, ip) VALUES (?,?,?,?)",
                phone, event, safeDetail, safeIp);
        } catch (Exception e) {
            log.warn("Audit write failed for event {}: {}", event, e.getMessage());
        }
    }
}
