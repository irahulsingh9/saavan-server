package com.saavan.server.spring.config;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@RestController
public class ReadyController {
    private final JdbcTemplate jdbc;

    public ReadyController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping("/ready")
    public Map<String, Object> ready() {
        try {
            jdbc.queryForObject("SELECT 1", Integer.class);
            return Map.of("status", "ready");
        } catch (Exception e) {
            return Map.of("status", "not ready", "error", e.getMessage());
        }
    }
}
