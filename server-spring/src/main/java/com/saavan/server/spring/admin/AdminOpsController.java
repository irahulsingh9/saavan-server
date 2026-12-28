package com.saavan.server.spring.admin;

import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/admin")
public class AdminOpsController {

    private final AdminService admin;
    private final JdbcTemplate jdbc;

    public AdminOpsController(AdminService admin, JdbcTemplate jdbc) {
        this.admin = admin;
        this.jdbc = jdbc;
    }

    @GetMapping("/activity")
    public Map<String, Object> activity(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                        @RequestParam(name = "range", defaultValue = "30d") String range) {
        requireAdmin(key);
        String r = range == null ? "30d" : range.toLowerCase();
        String unit = switch (r) {
            case "24h" -> "hour";
            case "365d" -> "month";
            default -> "day";
        };
        String interval = switch (r) {
            case "24h" -> "24 hours";
            case "7d" -> "7 days";
            case "30d" -> "30 days";
            case "365d" -> "365 days";
            default -> "30 days";
        };
        String fmt = "hour".equals(unit) ? "YYYY-MM-DD HH24:00" : "month".equals(unit) ? "YYYY-MM" : "YYYY-MM-DD";
        List<Map<String, Object>> series = jdbc.queryForList(
            "SELECT to_char(bucket, '" + fmt + "') AS t, " +
            "COALESCE(SUM(CASE WHEN event_type='login' THEN cnt END),0) AS logins, " +
            "COALESCE(SUM(CASE WHEN event_type='app_open' THEN cnt END),0) AS opens " +
            "FROM (SELECT date_trunc('" + unit + "', created_at) AS bucket, event_type, COUNT(*) AS cnt " +
            "      FROM app_events WHERE created_at >= NOW() - INTERVAL '" + interval + "' GROUP BY 1,2) s " +
            "GROUP BY bucket ORDER BY bucket");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("range", r);
        out.put("series", series);
        return out;
    }

    @GetMapping("/catalog")
    public Map<String, Object> catalog(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> tracks = jdbc.queryForList(
            "SELECT t.id, t.title, t.artist, t.album, t.duration_seconds, t.created_at, " +
            "COALESCE(p.plays,0) AS plays, COALESCE(d.downloads,0) AS downloads " +
            "FROM tracks t " +
            "LEFT JOIN (SELECT track_id, COUNT(*) AS plays FROM listening_history GROUP BY track_id) p ON p.track_id=t.id " +
            "LEFT JOIN (SELECT track_id, COUNT(*) AS downloads FROM downloads GROUP BY track_id) d ON d.track_id=t.id " +
            "ORDER BY plays DESC, t.id");
        List<Map<String, Object>> playlists = jdbc.queryForList(
            "SELECT p.id, p.name, p.phone, p.created_at, COUNT(pt.track_id) AS track_count " +
            "FROM playlists p LEFT JOIN playlist_tracks pt ON pt.playlist_id=p.id " +
            "GROUP BY p.id, p.name, p.phone, p.created_at ORDER BY p.created_at DESC LIMIT 200");
        long totalSeconds = 0;
        long totalPlays = 0;
        long totalDownloads = 0;
        for (Map<String, Object> t : tracks) {
            totalSeconds += num(t.get("duration_seconds"));
            totalPlays += num(t.get("plays"));
            totalDownloads += num(t.get("downloads"));
        }
        Map<String, Object> totals = new LinkedHashMap<>();
        totals.put("tracks", (long) tracks.size());
        totals.put("playlists", (long) jdbc.queryForObject("SELECT COUNT(*) FROM playlists", Long.class));
        totals.put("plays", totalPlays);
        totals.put("downloads", totalDownloads);
        totals.put("durationSeconds", totalSeconds);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tracks", tracks);
        out.put("playlists", playlists);
        out.put("totals", totals);
        return out;
    }

    @GetMapping("/artists")
    public Map<String, Object> artists(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT t.artist AS name, COUNT(DISTINCT t.id) AS tracks, COALESCE(SUM(lp.plays),0) AS plays, " +
            "a.id AS artist_id, a.label, a.primary_genre, COALESCE(a.monthly_listeners,0) AS monthly_listeners, " +
            "COALESCE(a.followers,0) AS followers, COALESCE(a.verified,false) AS verified " +
            "FROM tracks t " +
            "LEFT JOIN (SELECT track_id, COUNT(*) AS plays FROM listening_history GROUP BY track_id) lp ON lp.track_id=t.id " +
            "LEFT JOIN artists a ON LOWER(a.name)=LOWER(t.artist) " +
            "GROUP BY t.artist, a.id, a.label, a.primary_genre, a.monthly_listeners, a.followers, a.verified " +
            "ORDER BY plays DESC, t.artist");
        long verified = rows.stream().filter(r -> Boolean.TRUE.equals(r.get("verified"))).count();
        long pending = rows.size() - verified;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("artists", rows);
        out.put("totals", Map.of("total", (long) rows.size(), "verified", verified, "pending", pending));
        return out;
    }

    @PostMapping("/artists/verify")
    public Map<String, Object> verifyArtist(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                            @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String name = body == null || body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
        if (name.isEmpty()) throw new IllegalArgumentException("name required");
        boolean verified = body.get("verified") == null || Boolean.parseBoolean(String.valueOf(body.get("verified")));
        jdbc.update(
            "INSERT INTO artists (name, verified) VALUES (?, ?) " +
            "ON CONFLICT (name) DO UPDATE SET verified = EXCLUDED.verified",
            name, verified);
        return Map.of("ok", true, "name", name, "verified", verified);
    }

    @GetMapping("/ads")
    public Map<String, Object> ads(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> campaigns = jdbc.queryForList(
            "SELECT id, brand, format, targeting, impressions, ctr_ltr, spend, status, created_at " +
            "FROM ad_campaigns ORDER BY created_at DESC");
        List<Map<String, Object>> broadcasts = jdbc.queryForList(
            "SELECT id, title, audience, body, created_by, created_at FROM admin_broadcasts ORDER BY created_at DESC LIMIT 20");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("campaigns", campaigns);
        out.put("broadcasts", broadcasts);
        return out;
    }

    @PostMapping("/ads/{id}/status")
    public Map<String, Object> adStatus(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                        @PathVariable("id") long id,
                                        @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String status = body == null || body.get("status") == null ? "" : String.valueOf(body.get("status"));
        if (!status.equals("Live") && !status.equals("Paused")) throw new IllegalArgumentException("status must be Live or Paused");
        jdbc.update("UPDATE ad_campaigns SET status=? WHERE id=?", status, id);
        return Map.of("ok", true, "id", id, "status", status);
    }

    @PostMapping("/broadcasts")
    public Map<String, Object> broadcast(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                         @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String title = body == null || body.get("title") == null ? "" : String.valueOf(body.get("title")).trim();
        if (title.isEmpty()) throw new IllegalArgumentException("title required");
        String audience = body.get("audience") == null ? "All India" : String.valueOf(body.get("audience"));
        String text = body.get("body") == null ? "" : String.valueOf(body.get("body"));
        Long id = jdbc.queryForObject(
            "INSERT INTO admin_broadcasts (title, audience, body, created_by) VALUES (?,?,?,?) RETURNING id",
            Long.class, title, audience, text, "admin");
        return Map.of("ok", true, "id", id == null ? 0 : id);
    }

    @GetMapping("/moderation")
    public Map<String, Object> moderation(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> tickets = jdbc.queryForList(
            "SELECT id, target, category, summary, status, created_at FROM moderation_tickets ORDER BY created_at DESC LIMIT 200");
        return Map.of("tickets", tickets);
    }

    @PostMapping("/moderation/{id}/decision")
    public Map<String, Object> moderationDecision(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                                  @PathVariable("id") long id,
                                                  @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String status = body == null || body.get("status") == null ? "Resolved" : String.valueOf(body.get("status"));
        jdbc.update("UPDATE moderation_tickets SET status=? WHERE id=?", status, id);
        return Map.of("ok", true, "id", id, "status", status);
    }

    @GetMapping("/regions")
    public Map<String, Object> regions(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, region, languages, listeners, avg_hours, latency_ms, status FROM regional_circles ORDER BY listeners DESC");
        return Map.of("regions", rows);
    }

    @GetMapping("/royalties")
    public Map<String, Object> royalties(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, label, streams, payout, tax_status, status, created_at FROM royalty_agreements ORDER BY streams DESC");
        return Map.of("agreements", rows);
    }

    @PostMapping("/royalties/{id}/approve")
    public Map<String, Object> approveRoyalty(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                              @PathVariable("id") long id) {
        requireAdmin(key);
        jdbc.update("UPDATE royalty_agreements SET status='Settled' WHERE id=?", id);
        return Map.of("ok", true, "id", id, "status", "Settled");
    }

    @GetMapping("/preregistrations")
    public Map<String, Object> preregistrations(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, name, phone, email, created_at FROM pre_registrations ORDER BY created_at DESC LIMIT 1000");
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations", Long.class);
        Long today = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations WHERE created_at >= CURRENT_DATE", Long.class);
        Long week = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations WHERE created_at >= NOW() - INTERVAL '7 days'", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("registrations", rows);
        out.put("totals", Map.of("total", total == null ? 0L : total, "today", today == null ? 0L : today, "week", week == null ? 0L : week));
        return out;
    }

    @GetMapping("/settings")
    public Map<String, Object> settings(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        Map<String, String> out = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT key, value FROM admin_settings ORDER BY key")) {
            out.put(String.valueOf(row.get("key")), row.get("value") == null ? "" : String.valueOf(row.get("value")));
        }
        return Map.of("settings", out);
    }

    @PutMapping("/settings")
    public Map<String, Object> saveSettings(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                            @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        Map<String, Object> settings = body == null ? null : (body.get("settings") instanceof Map<?, ?> m ? castMap(m) : body);
        if (settings == null) throw new IllegalArgumentException("settings required");
        int saved = 0;
        for (Map.Entry<String, Object> e : settings.entrySet()) {
            String k = String.valueOf(e.getKey()).trim();
            if (k.isEmpty() || k.length() > 120) continue;
            String v = e.getValue() == null ? "" : String.valueOf(e.getValue());
            jdbc.update(
                "INSERT INTO admin_settings (key, value, updated_at) VALUES (?,?,NOW()) " +
                "ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value, updated_at=NOW()",
                k, v);
            saved++;
        }
        return Map.of("ok", true, "saved", saved);
    }

    private static Map<String, Object> castMap(Map<?, ?> m) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<?, ?> e : m.entrySet()) out.put(String.valueOf(e.getKey()), e.getValue());
        return out;
    }

    private static long num(Object v) {
        return v instanceof Number n ? n.longValue() : 0L;
    }

    private void requireAdmin(String key) {
        if (!admin.isConfigured()) {
            throw new UnauthorizedException("admin key not configured");
        }
        if (!admin.isAuthorized(key)) {
            throw new UnauthorizedException("invalid admin key");
        }
    }
}
