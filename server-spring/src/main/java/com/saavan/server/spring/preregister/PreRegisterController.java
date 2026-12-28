package com.saavan.server.spring.preregister;

import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/** Public pre-registration for early access. Stored on the Saavan server. */
@RestController
public class PreRegisterController {

    private static final Pattern EMAIL = Pattern.compile("^[^\\s@]+@[^\\s@]+\\.[^\\s@]+$");
    private final JdbcTemplate jdbc;
    private final RateLimiter limiter = new RateLimiter(20, 60_000L);

    public PreRegisterController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @PostMapping("/api/preregister")
    public Map<String, Object> register(@RequestBody(required = false) Map<String, Object> body,
                                        HttpServletRequest req) {
        if (!limiter.allow(clientIp(req))) {
            throw new RateLimitException("Too many attempts. Try again shortly.");
        }
        String name = str(body, "name").trim().replaceAll("\\s+", " ");
        if (name.length() < 2 || name.length() > 80) {
            throw new IllegalArgumentException("Please enter your name.");
        }
        String phone = normalizePhone(str(body, "phone"));
        String email = str(body, "email").trim();
        if (!email.isEmpty() && (email.length() > 200 || !EMAIL.matcher(email).matches())) {
            throw new IllegalArgumentException("Please enter a valid email or leave it empty.");
        }

        List<Map<String, Object>> existing = jdbc.queryForList(
            "SELECT id FROM pre_registrations WHERE phone=?", phone);
        boolean already = !existing.isEmpty();
        long id;
        if (already) {
            id = ((Number) existing.get(0).get("id")).longValue();
            jdbc.update("UPDATE pre_registrations SET name=?, email=CASE WHEN ?<>'' THEN ? ELSE email END WHERE id=?",
                name, email, email, id);
        } else {
            Long newId = jdbc.queryForObject(
                "INSERT INTO pre_registrations (name, phone, email) VALUES (?,?,?) RETURNING id",
                Long.class, name, phone, email.isEmpty() ? null : email);
            id = newId == null ? 0L : newId;
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("id", id);
        out.put("alreadyRegistered", already);
        out.put("message", already
            ? "You are already pre-registered. We will contact you when Saavan opens."
            : "You are pre-registered for early access.");
        return out;
    }

    @GetMapping("/api/preregister/status")
    public Map<String, Object> status() {
        Long count = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("open", true);
        out.put("count", count == null ? 0L : count);
        return out;
    }

    private static String str(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) return "";
        return String.valueOf(body.get(key));
    }

    private static String normalizePhone(String raw) {
        String digits = raw.replaceAll("[^0-9]", "");
        if (digits.length() == 12 && digits.startsWith("91")) digits = digits.substring(2);
        else if (digits.length() == 11 && digits.startsWith("0")) digits = digits.substring(1);
        if (digits.length() != 10) {
            throw new IllegalArgumentException("Please enter a valid 10-digit mobile number.");
        }
        return "+91" + digits;
    }

    private static String clientIp(HttpServletRequest req) {
        String fwd = req.getHeader("X-Forwarded-For");
        if (fwd != null && !fwd.isBlank()) return fwd.split(",")[0].trim();
        String ip = req.getRemoteAddr();
        return ip == null ? "unknown" : ip;
    }
}
