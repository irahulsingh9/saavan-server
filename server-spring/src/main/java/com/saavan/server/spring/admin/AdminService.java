package com.saavan.server.spring.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@Service
public class AdminService {

    private final JdbcTemplate jdbc;
    private final String adminKey;

    public AdminService(JdbcTemplate jdbc, @Value("${saavan.admin.key:}") String adminKey) {
        this.jdbc = jdbc;
        this.adminKey = adminKey == null ? "" : adminKey.trim();
    }

    public boolean isConfigured() {
        return !adminKey.isBlank();
    }

    public boolean isAuthorized(String provided) {
        if (!isConfigured() || provided == null || provided.isBlank()) return false;
        return MessageDigest.isEqual(
            adminKey.getBytes(StandardCharsets.UTF_8),
            provided.trim().getBytes(StandardCharsets.UTF_8));
    }

    public void recordEvent(String phone, String eventType, String method) {
        if (phone == null || phone.isBlank() || eventType == null || eventType.isBlank()) return;
        try {
            jdbc.update("INSERT INTO app_events (phone, event_type, method) VALUES (?,?,?)",
                phone, eventType, method);
        } catch (Exception ignored) {
            // Analytics must never break login/app flows.
        }
    }

    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("totalUsers", qLong("SELECT COUNT(*) FROM users"));
        out.put("activeUsers24h", qLong("SELECT COUNT(DISTINCT phone) FROM app_events WHERE created_at >= NOW() - INTERVAL '24 hours'"));
        out.put("logins24h", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND created_at >= NOW() - INTERVAL '24 hours'"));
        out.put("opens24h", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND created_at >= NOW() - INTERVAL '24 hours'"));
        out.put("logins30d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND created_at >= NOW() - INTERVAL '30 days'"));
        out.put("opens30d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND created_at >= NOW() - INTERVAL '30 days'"));
        out.put("logins365d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND created_at >= NOW() - INTERVAL '365 days'"));
        out.put("opens365d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND created_at >= NOW() - INTERVAL '365 days'"));
        out.put("totalPlaylists", qLong("SELECT COUNT(*) FROM playlists"));
        out.put("totalDownloads", qLong("SELECT COUNT(*) FROM downloads"));
        out.put("totalTracks", qLong("SELECT COUNT(*) FROM tracks"));
        out.put("loginMethods", jdbc.queryForList(
            "SELECT COALESCE(method,'unknown') AS method, COUNT(*) AS count " +
            "FROM app_events WHERE event_type='login' GROUP BY COALESCE(method,'unknown') ORDER BY count DESC"));
        out.put("dailySeries30d", jdbc.queryForList(
            "SELECT to_char(day, 'YYYY-MM-DD') AS day, " +
            "COALESCE(SUM(CASE WHEN event_type='login' THEN cnt END),0) AS logins, " +
            "COALESCE(SUM(CASE WHEN event_type='app_open' THEN cnt END),0) AS opens " +
            "FROM (SELECT date_trunc('day', created_at) AS day, event_type, COUNT(*) AS cnt " +
            "      FROM app_events WHERE created_at >= NOW() - INTERVAL '30 days' GROUP BY 1,2) t " +
            "GROUP BY day ORDER BY day"));
        out.put("monthlySeries12m", jdbc.queryForList(
            "SELECT to_char(month, 'YYYY-MM') AS month, " +
            "COALESCE(SUM(CASE WHEN event_type='login' THEN cnt END),0) AS logins, " +
            "COALESCE(SUM(CASE WHEN event_type='app_open' THEN cnt END),0) AS opens " +
            "FROM (SELECT date_trunc('month', created_at) AS month, event_type, COUNT(*) AS cnt " +
            "      FROM app_events WHERE created_at >= NOW() - INTERVAL '365 days' GROUP BY 1,2) t " +
            "GROUP BY month ORDER BY month"));
        out.put("topTracks", jdbc.queryForList(
            "SELECT t.id, t.title, t.artist, COUNT(*) AS plays " +
            "FROM listening_history lh JOIN tracks t ON t.id = lh.track_id " +
            "GROUP BY t.id, t.title, t.artist ORDER BY plays DESC LIMIT 10"));
        out.put("generatedAt", Instant.now().toString());
        return out;
    }

    public List<Map<String, Object>> users() {
        return jdbc.queryForList(
            "SELECT u.phone, u.created_at, " +
            "COALESCE(l.login_count,0) AS login_count, l.last_login, " +
            "COALESCE(o.opens_24h,0) AS opens_24h, COALESCE(o.opens_30d,0) AS opens_30d, COALESCE(o.opens_365d,0) AS opens_365d, " +
            "COALESCE(p.playlist_count,0) AS playlist_count, COALESCE(d.download_count,0) AS download_count, " +
            "COALESCE(m.method,'phone_otp') AS login_method " +
            "FROM users u " +
            "LEFT JOIN (SELECT phone, COUNT(*) AS login_count, MAX(created_at) AS last_login FROM app_events WHERE event_type='login' GROUP BY phone) l ON l.phone=u.phone " +
            "LEFT JOIN (SELECT phone, " +
            "  SUM(CASE WHEN created_at >= NOW() - INTERVAL '24 hours' THEN 1 ELSE 0 END) AS opens_24h, " +
            "  SUM(CASE WHEN created_at >= NOW() - INTERVAL '30 days' THEN 1 ELSE 0 END) AS opens_30d, " +
            "  SUM(CASE WHEN created_at >= NOW() - INTERVAL '365 days' THEN 1 ELSE 0 END) AS opens_365d " +
            "  FROM app_events WHERE event_type='app_open' GROUP BY phone) o ON o.phone=u.phone " +
            "LEFT JOIN (SELECT phone, COUNT(*) AS playlist_count FROM playlists GROUP BY phone) p ON p.phone=u.phone " +
            "LEFT JOIN (SELECT phone, COUNT(*) AS download_count FROM downloads GROUP BY phone) d ON d.phone=u.phone " +
            "LEFT JOIN (SELECT DISTINCT ON (phone) phone, method FROM app_events WHERE event_type='login' AND method IS NOT NULL ORDER BY phone, created_at DESC) m ON m.phone=u.phone " +
            "ORDER BY COALESCE(l.last_login, u.created_at) DESC LIMIT 500");
    }

    public Map<String, Object> userDetail(String phone) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("phone", phone);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT phone, created_at FROM users WHERE phone=?", phone);
        out.put("exists", !rows.isEmpty());
        out.put("createdAt", rows.isEmpty() ? null : rows.get(0).get("created_at"));
        out.put("loginCount", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND phone=?", phone));
        out.put("logins24h", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND phone=? AND created_at >= NOW() - INTERVAL '24 hours'", phone));
        out.put("logins30d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND phone=? AND created_at >= NOW() - INTERVAL '30 days'", phone));
        out.put("logins365d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='login' AND phone=? AND created_at >= NOW() - INTERVAL '365 days'", phone));
        out.put("opens24h", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND phone=? AND created_at >= NOW() - INTERVAL '24 hours'", phone));
        out.put("opens30d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND phone=? AND created_at >= NOW() - INTERVAL '30 days'", phone));
        out.put("opens365d", qLong("SELECT COUNT(*) FROM app_events WHERE event_type='app_open' AND phone=? AND created_at >= NOW() - INTERVAL '365 days'", phone));
        out.put("loginMethod", qStr("SELECT method FROM app_events WHERE event_type='login' AND phone=? AND method IS NOT NULL ORDER BY created_at DESC LIMIT 1", phone));
        out.put("playlists", jdbc.queryForList(
            "SELECT p.id, p.name, p.created_at, COUNT(pt.track_id) AS track_count " +
            "FROM playlists p LEFT JOIN playlist_tracks pt ON pt.playlist_id=p.id " +
            "WHERE p.phone=? GROUP BY p.id, p.name, p.created_at ORDER BY p.created_at DESC", phone));
        out.put("downloads", jdbc.queryForList(
            "SELECT d.track_id, t.title, t.artist, d.created_at FROM downloads d JOIN tracks t ON t.id=d.track_id " +
            "WHERE d.phone=? ORDER BY d.created_at DESC LIMIT 200", phone));
        out.put("recentEvents", jdbc.queryForList(
            "SELECT event_type, method, created_at FROM app_events WHERE phone=? ORDER BY created_at DESC LIMIT 50", phone));
        return out;
    }

    private long qLong(String sql, Object... args) {
        Long v = jdbc.queryForObject(sql, Long.class, args);
        return v == null ? 0L : v;
    }

    private String qStr(String sql, Object... args) {
        List<String> list = jdbc.queryForList(sql, String.class, args);
        return list.isEmpty() ? null : list.get(0);
    }
}
