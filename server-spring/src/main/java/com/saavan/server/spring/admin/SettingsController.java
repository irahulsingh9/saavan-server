package com.saavan.server.spring.admin;

import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.*;

@RestController
@RequestMapping("/api/settings")
public class SettingsController {

    private final JdbcTemplate jdbc;

    public SettingsController(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @GetMapping
    public Map<String, Object> getSettings(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT event_type, method FROM app_events WHERE phone = ? AND event_type LIKE 'setting_%' ORDER BY created_at DESC",
            phone);
        Map<String, String> settings = new LinkedHashMap<>();
        for (Map<String, Object> r : rows) {
            String key = ((String) r.get("event_type")).replace("setting_", "");
            if (!settings.containsKey(key)) {
                settings.put(key, (String) r.get("method"));
            }
        }
        return Map.of("settings", settings);
    }

    @PostMapping
    public Map<String, Object> updateSettings(@RequestBody Map<String, String> body, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        for (Map.Entry<String, String> e : body.entrySet()) {
            jdbc.update("INSERT INTO app_events (phone, event_type, method) VALUES (?,?,?)",
                phone, "setting_" + e.getKey(), e.getValue());
        }
        return Map.of("updated", true);
    }

    @PostMapping("/genres")
    public Map<String, Object> saveGenres(@RequestBody Map<String, Object> body, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        Object genres = body == null ? null : body.get("genres");
        jdbc.update("INSERT INTO app_events (phone, event_type, method) VALUES (?,?,?)",
            phone, "onboarding_genres", genres == null ? "" : genres.toString());
        return Map.of("saved", true);
    }

    @GetMapping("/genres")
    public Map<String, Object> getGenres(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT method FROM app_events WHERE phone = ? AND event_type = 'onboarding_genres' ORDER BY created_at DESC LIMIT 1",
            phone);
        String genres = rows.isEmpty() ? "" : (String) rows.get(0).get("method");
        return Map.of("genres", genres);
    }
}
