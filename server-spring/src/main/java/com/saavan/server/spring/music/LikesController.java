package com.saavan.server.spring.music;

import com.saavan.server.spring.admin.AdminService;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Liked songs per user, plus admin listing so the dashboard shows every like. */
@RestController
public class LikesController {

    private final JdbcTemplate jdbc;
    private final AdminService admin;

    public LikesController(JdbcTemplate jdbc, AdminService admin) {
        this.jdbc = jdbc;
        this.admin = admin;
    }

    @GetMapping("/api/likes")
    public Map<String, Object> mine(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT provider, source_id, title, artist, artwork_url, created_at FROM user_likes WHERE phone = ? ORDER BY created_at DESC LIMIT 500",
            jwt.getSubject());
        List<Map<String, Object>> items = new ArrayList<>();
        for (Map<String, Object> r : rows) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("source", r.get("provider"));
            m.put("id", r.get("source_id"));
            m.put("title", r.get("title"));
            m.put("artist", r.get("artist"));
            m.put("artworkUrl", r.get("artwork_url"));
            m.put("createdAt", String.valueOf(r.get("created_at")));
            items.add(m);
        }
        return Map.of("count", items.size(), "items", items);
    }

    @PostMapping("/api/likes")
    public Map<String, Object> like(@AuthenticationPrincipal Jwt jwt, @RequestBody(required = false) Map<String, Object> body) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        if (body == null) throw new IllegalArgumentException("body is required");
        String provider = str(body.get("source"), str(body.get("provider"), "saavan"));
        String sourceId = str(body.get("id"), str(body.get("sourceId"), ""));
        String title = str(body.get("title"), "");
        if (sourceId.isBlank() || title.isBlank()) throw new IllegalArgumentException("id and title are required");
        String artist = str(body.get("artist"), "");
        String artwork = str(body.get("artworkUrl"), "");
        jdbc.update(
            "INSERT INTO user_likes (phone, provider, source_id, title, artist, artwork_url) VALUES (?,?,?,?,?,?) " +
            "ON CONFLICT (phone, provider, source_id) DO UPDATE SET title=EXCLUDED.title, artist=EXCLUDED.artist, artwork_url=EXCLUDED.artwork_url",
            jwt.getSubject(), provider, sourceId, title, artist, artwork);
        return Map.of("liked", true);
    }

    @DeleteMapping("/api/likes")
    public Map<String, Object> unlike(@AuthenticationPrincipal Jwt jwt,
                                      @RequestParam(name = "provider", required = false, defaultValue = "") String provider,
                                      @RequestParam(name = "id", required = false, defaultValue = "") String id) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        if (id.isBlank()) throw new IllegalArgumentException("id is required");
        int n = provider.isBlank()
            ? jdbc.update("DELETE FROM user_likes WHERE phone = ? AND source_id = ?", jwt.getSubject(), id)
            : jdbc.update("DELETE FROM user_likes WHERE phone = ? AND provider = ? AND source_id = ?", jwt.getSubject(), provider, id);
        return Map.of("removed", n);
    }

    /** Admin dashboard: every liked song across all users. */
    @GetMapping("/api/admin/likes")
    public Map<String, Object> adminLikes(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        if (!admin.isConfigured()) throw new UnauthorizedException("admin key not configured");
        if (!admin.isAuthorized(key)) throw new UnauthorizedException("invalid admin key");
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, phone, provider, source_id, title, artist, artwork_url, created_at FROM user_likes ORDER BY created_at DESC LIMIT 500");
        Long users = jdbc.queryForObject("SELECT COUNT(DISTINCT phone) FROM user_likes", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", rows.size());
        out.put("users", users == null ? 0 : users);
        out.put("items", rows);
        return out;
    }

    private static String str(Object o, String fallback) {
        if (o == null) return fallback;
        String s = String.valueOf(o).trim();
        return s.isEmpty() ? fallback : s;
    }
}
