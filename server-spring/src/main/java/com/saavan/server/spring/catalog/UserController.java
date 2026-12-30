package com.saavan.server.spring.catalog;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** App user data: profile, personal info, preferences and support messages. All need a user token. */
@RestController
@RequestMapping("/api/user")
public class UserController {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public UserController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @GetMapping("/profile")
    public Map<String, Object> getProfile(@AuthenticationPrincipal Jwt jwt) {
        String phone = phone(jwt);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("phone", phone);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT name, email, avatar_url, country, gender, updated_at FROM user_profiles WHERE phone = ?", phone);
        Map<String, Object> p = rows.isEmpty() ? Map.of() : rows.get(0);
        out.put("name", p.getOrDefault("name", ""));
        out.put("email", p.getOrDefault("email", ""));
        out.put("avatarUrl", p.getOrDefault("avatar_url", ""));
        out.put("country", p.getOrDefault("country", "India"));
        out.put("gender", p.getOrDefault("gender", ""));
        out.put("updatedAt", String.valueOf(p.getOrDefault("updated_at", "")));
        return out;
    }

    @PostMapping("/profile")
    public Map<String, Object> saveProfile(@AuthenticationPrincipal Jwt jwt, @RequestBody(required = false) Map<String, Object> body) {
        String phone = phone(jwt);
        Map<String, Object> b = body == null ? Map.of() : body;
        String name = str(b.get("name"), "");
        String email = str(b.get("email"), "");
        String avatar = str(b.get("avatarUrl"), "");
        String country = str(b.get("country"), "India");
        String gender = str(b.get("gender"), "");
        if (name.length() > 120 || email.length() > 200 || avatar.length() > 600 || country.length() > 80 || gender.length() > 20) {
            throw new IllegalArgumentException("profile field too long");
        }
        if (!email.isEmpty() && !email.matches("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")) {
            throw new IllegalArgumentException("invalid email");
        }
        jdbc.update("INSERT INTO user_profiles (phone, name, email, avatar_url, country, gender, updated_at) VALUES (?,?,?,?,?,?,NOW()) " +
                "ON CONFLICT (phone) DO UPDATE SET name=EXCLUDED.name, email=EXCLUDED.email, avatar_url=EXCLUDED.avatar_url, country=EXCLUDED.country, gender=EXCLUDED.gender, updated_at=NOW()",
            phone, name, email, avatar, country, gender);
        jdbc.update("INSERT INTO app_events (phone, event_type, method) VALUES (?,?,?)", phone, "profile_update", name);
        return Map.of("updated", true, "phone", phone);
    }

    @GetMapping("/preferences")
    public Map<String, Object> getPreferences(@AuthenticationPrincipal Jwt jwt) {
        String phone = phone(jwt);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT prefs, updated_at FROM user_preferences WHERE phone = ?", phone);
        Map<String, Object> prefs = new LinkedHashMap<>();
        String updatedAt = null;
        if (!rows.isEmpty()) {
            updatedAt = String.valueOf(rows.get(0).get("updated_at"));
            try {
                JsonNode node = mapper.readTree(String.valueOf(rows.get(0).get("prefs")));
                if (node.isObject()) {
                    node.fields().forEachRemaining(e -> prefs.put(e.getKey(), mapper.convertValue(e.getValue(), Object.class)));
                }
            } catch (Exception ignored) {
                // Corrupt prefs fall back to defaults.
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("phone", phone);
        out.put("preferences", prefs);
        out.put("updatedAt", updatedAt);
        return out;
    }

    @PutMapping("/preferences")
    @PostMapping("/preferences")
    public Map<String, Object> savePreferences(@AuthenticationPrincipal Jwt jwt, @RequestBody(required = false) Map<String, Object> body) {
        String phone = phone(jwt);
        if (body == null) throw new IllegalArgumentException("body is required");
        Object wrapped = body.get("preferences");
        Map<String, Object> incoming = new LinkedHashMap<>();
        if (wrapped instanceof Map<?, ?> m) {
            for (Map.Entry<?, ?> e : m.entrySet()) incoming.put(String.valueOf(e.getKey()), e.getValue());
        } else {
            incoming.putAll(body);
        }
        // Merge with existing preferences so a partial update never drops saved values.
        Map<String, Object> merged = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT prefs FROM user_preferences WHERE phone = ?", phone);
        if (!rows.isEmpty()) {
            try {
                JsonNode node = mapper.readTree(String.valueOf(rows.get(0).get("prefs")));
                if (node.isObject()) node.fields().forEachRemaining(e -> merged.put(e.getKey(), mapper.convertValue(e.getValue(), Object.class)));
            } catch (Exception ignored) {
                // ignore corrupt saved prefs
            }
        }
        merged.putAll(incoming);
        if (merged.size() > 60) throw new IllegalArgumentException("too many preference keys");
        String json;
        try {
            json = mapper.writeValueAsString(merged);
        } catch (Exception e) {
            throw new IllegalArgumentException("invalid preferences");
        }
        if (json.length() > 20000) throw new IllegalArgumentException("preferences too large");
        jdbc.update("INSERT INTO user_preferences (phone, prefs, updated_at) VALUES (?,?,NOW()) " +
            "ON CONFLICT (phone) DO UPDATE SET prefs=EXCLUDED.prefs, updated_at=NOW()", phone, json);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("saved", true);
        out.put("preferences", merged);
        return out;
    }

    @GetMapping("/support/messages")
    public List<Map<String, Object>> supportMessages(@AuthenticationPrincipal Jwt jwt) {
        String phone = phone(jwt);
        return jdbc.queryForList("SELECT id, topic, message, status, created_at FROM support_messages WHERE phone = ? ORDER BY id DESC LIMIT 100", phone);
    }

    @PostMapping("/support/messages")
    public Map<String, Object> sendSupportMessage(@AuthenticationPrincipal Jwt jwt, @RequestBody(required = false) Map<String, Object> body) {
        String phone = phone(jwt);
        String message = str(body == null ? null : body.get("message"), "");
        String topic = str(body == null ? null : body.get("topic"), "Other");
        if (message.isEmpty()) throw new IllegalArgumentException("message is required");
        if (message.length() > 2000) throw new IllegalArgumentException("message too long");
        if (topic.length() > 60) topic = topic.substring(0, 60);
        Long id = jdbc.queryForObject("INSERT INTO support_messages (phone, topic, message) VALUES (?,?,?) RETURNING id",
            Long.class, phone, topic, message);
        return Map.of("created", true, "id", id == null ? 0 : id);
    }

    private String phone(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null) throw new UnauthorizedException("authentication required");
        return jwt.getSubject();
    }

    private static String str(Object o, String fallback) {
        if (o == null) return fallback;
        return String.valueOf(o).trim();
    }
}
