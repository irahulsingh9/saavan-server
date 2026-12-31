package com.saavan.server.spring.admin;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.saavan.server.spring.security.UnauthorizedException;
import com.saavan.server.spring.sms.SmtpEmailSender;
import com.saavan.server.spring.sms.SmsSender;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

@RestController
@RequestMapping("/api/admin")
public class AdminOpsController {

    private static final Set<String> SITE_KEYS = Set.of(
        "hero", "callouts", "features", "roadmap", "setup", "devinfo", "faq");

    private final AdminService admin;
    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;
    private final SmsSender sms;
    private final SmtpEmailSender emailSender;

    public AdminOpsController(AdminService admin, JdbcTemplate jdbc, ObjectMapper mapper, SmsSender sms) {
        this.admin = admin;
        this.jdbc = jdbc;
        this.mapper = mapper;
        this.sms = sms;
        String smtpHost = env("SAAVAN_SMTP_HOST", "smtp.gmail.com");
        int smtpPort = Integer.parseInt(env("SAAVAN_SMTP_PORT", "587"));
        String smtpUser = env("SAAVAN_SMTP_USER", "");
        String smtpPass = env("SAAVAN_SMTP_PASS", "");
        this.emailSender = (smtpUser.isBlank() || smtpPass.isBlank())
                ? null : new SmtpEmailSender(smtpHost, smtpPort, smtpUser, smtpPass);
    }

    private static String env(String key, String def) {
        String v = System.getenv(key);
        if (v == null || v.isBlank()) v = System.getProperty(key.toLowerCase().replace('_', '.'));
        return (v == null || v.isBlank()) ? def : v.trim();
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

    @PostMapping("/broadcast-launch")
    public Map<String, Object> broadcastLaunch(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                              @RequestBody(required = false) Map<String, Object> body) {
        requireAdmin(key);
        String msg = body != null && body.get("message") != null
                ? String.valueOf(body.get("message"))
                : "Saavan Android app ab live hai! 12 baje download karo: https://saavan-server.onrender.com";
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT name, phone, email FROM pre_registrations");
        int sent = 0, skipped = 0, emailSmsTried = 0, emailSmsOk = 0;
        // Prefix-based carrier detection (best-effort; MNP makes this unreliable).
        // Returns the most likely gateway for a number; falls back to all 5 if unknown.
        java.util.function.Function<String, String[]> detectGateways = (num) -> {
            String d = num.replaceAll("[^0-9]", "");
            if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
            if (d.length() != 10) return new String[]{"airtelmail.in", "jio.com", "vodafone.in", "bsnl.in", "idea.com"};
            String p4 = d.substring(0, 4);
            // Airtel prefixes
            if (p4.matches("981[0189]|989[19]|991[01]|995[38]|9968|9971|999[09]|8800|8826|8860|7011|7042|7065|7303|7827|7838|844[78]|8527|858[5-8]"))
                return new String[]{"airtelmail.in"};
            // Jio prefixes
            if (p4.matches("600[0-5]|700[0-9]|7979|798[0-9]|799[0-9]|885[0-9]|9157|932[1-3]|951[0-9]|964[0-9]|965[0-9]|966[0-9]|967[0-9]|968[0-9]|969[0-9]"))
                return new String[]{"jio.com"};
            // Vodafone prefixes
            if (p4.matches("982[01]|9833|9870|9920|9930|996[79]|8108|973[0-9]|974[0-9]|976[0-9]|977[0-9]"))
                return new String[]{"vodafone.in"};
            // BSNL prefixes
            if (p4.matches("94[0-9]{2}|95[0-9]{2}"))
                return new String[]{"bsnl.in"};
            // Idea prefixes
            if (p4.matches("971[0-9]|972[0-9]|975[0-9]|982[6-9]|987[1-9]|989[02-8]"))
                return new String[]{"idea.com"};
            // Unknown: try all
            return new String[]{"airtelmail.in", "jio.com", "vodafone.in", "bsnl.in", "idea.com"};
        };
        for (Map<String, Object> r : rows) {
            String phone = String.valueOf(r.get("phone"));
            String email = r.get("email") == null ? null : String.valueOf(r.get("email"));
            // SMS only to users without email (email ones already notified by email)
            if (email == null || email.isBlank() || "null".equals(email)) {
                boolean ok = false;
                try { sms.send(phone, msg); ok = true; sent++; }
                catch (Exception e) { System.err.println("SMS failed for " + phone + ": " + e.getMessage()); }
                // Email-to-SMS fallback (best-effort, Indian carrier gateways)
                if (!ok && emailSender != null) {
                    String digits = phone.replaceAll("[^0-9]", "");
                    if (digits.length() == 12 && digits.startsWith("91")) digits = digits.substring(2);
                    if (digits.length() == 10) {
                        String[] gws = detectGateways.apply(phone);
                        for (String gw : gws) {
                            emailSmsTried++;
                            String addr = digits + "@" + gw;
                            boolean r2 = emailSender.send(addr, "Saavan launch", msg);
                            if (r2) { emailSmsOk++; System.out.println("Email-to-SMS OK: " + addr); }
                            else System.err.println("Email-to-SMS FAIL: " + addr);
                        }
                    }
                }
                if (!ok) skipped++;
            } else {
                skipped++;
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("total", rows.size());
        out.put("smsSent", sent);
        out.put("emailSmsTried", emailSmsTried);
        out.put("emailSmsOk", emailSmsOk);
        out.put("skippedEmailUsers", skipped);
        return out;
    }

    @GetMapping("/site")
    public Map<String, Object> site(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        Map<String, Object> sections = new LinkedHashMap<>();
        for (Map<String, Object> row : jdbc.queryForList("SELECT key, value FROM site_content ORDER BY key")) {
            String k = String.valueOf(row.get("key"));
            String v = row.get("value") == null ? "" : String.valueOf(row.get("value"));
            try {
                sections.put(k, mapper.readValue(v, Object.class));
            } catch (Exception e) {
                sections.put(k, v);
            }
        }
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM site_visits", Long.class);
        Long today = jdbc.queryForObject("SELECT COUNT(*) FROM site_visits WHERE created_at >= CURRENT_DATE", Long.class);
        Long week = jdbc.queryForObject("SELECT COUNT(*) FROM site_visits WHERE created_at >= NOW() - INTERVAL '7 days'", Long.class);
        List<Map<String, Object>> recent = jdbc.queryForList(
            "SELECT path, referrer, created_at FROM site_visits ORDER BY created_at DESC LIMIT 50");
        Map<String, Object> stats = new LinkedHashMap<>();
        stats.put("totalVisits", total == null ? 0L : total);
        stats.put("todayVisits", today == null ? 0L : today);
        stats.put("weekVisits", week == null ? 0L : week);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sections", sections);
        out.put("stats", stats);
        out.put("recentVisits", recent);
        return out;
    }

    @PutMapping("/site")
    public Map<String, Object> saveSite(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                        @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        Object raw = body == null ? null : body.get("sections");
        if (!(raw instanceof Map<?, ?> sections)) throw new IllegalArgumentException("sections required");
        int saved = 0;
        for (Map.Entry<?, ?> e : sections.entrySet()) {
            String k = String.valueOf(e.getKey());
            if (!SITE_KEYS.contains(k)) continue;
            try {
                String json = mapper.writeValueAsString(e.getValue());
                jdbc.update(
                    "INSERT INTO site_content (key, value, updated_at) VALUES (?,?,NOW()) " +
                    "ON CONFLICT (key) DO UPDATE SET value=EXCLUDED.value, updated_at=NOW()",
                    k, json);
                saved++;
            } catch (Exception ex) {
                throw new IllegalArgumentException("Invalid content for " + k);
            }
        }
        return Map.of("ok", true, "saved", saved);
    }

    @GetMapping("/pro")
    public Map<String, Object> pro(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        List<Map<String, Object>> tiers = jdbc.queryForList(
            "SELECT id, name, price, description FROM pro_tiers ORDER BY sort_order, id");
        List<Map<String, Object>> checklist = jdbc.queryForList(
            "SELECT id, module, scope, owner, stage, chip, milestone FROM pro_checklist ORDER BY sort_order, id");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("tiers", tiers);
        out.put("checklist", checklist);
        return out;
    }

    @PostMapping("/ads")
    public Map<String, Object> createAd(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                        @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String brand = req(body, "brand");
        if (brand.isEmpty()) throw new IllegalArgumentException("brand required");
        String format = opt(body, "format");
        String targeting = opt(body, "targeting");
        long impressions = longVal(body, "impressions");
        double ctr = doubleVal(body, "ctr_ltr");
        double spend = doubleVal(body, "spend");
        String status = "Paused".equalsIgnoreCase(opt(body, "status")) ? "Paused" : "Live";
        Long id = jdbc.queryForObject(
            "INSERT INTO ad_campaigns (brand, format, targeting, impressions, ctr_ltr, spend, status) VALUES (?,?,?,?,?,?,?) RETURNING id",
            Long.class, brand, format, targeting, impressions, ctr, spend, status);
        return Map.of("ok", true, "id", id == null ? 0 : id);
    }

    @PostMapping("/moderation")
    public Map<String, Object> createTicket(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                            @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String target = req(body, "target");
        if (target.isEmpty()) throw new IllegalArgumentException("target required");
        String category = opt(body, "category");
        String summary = opt(body, "summary");
        Long id = jdbc.queryForObject(
            "INSERT INTO moderation_tickets (target, category, summary, status) VALUES (?,?,?,'Open') RETURNING id",
            Long.class, target, category, summary);
        return Map.of("ok", true, "id", id == null ? 0 : id);
    }

    @PostMapping("/regions")
    public Map<String, Object> createRegion(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                            @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String region = req(body, "region");
        if (region.isEmpty()) throw new IllegalArgumentException("region required");
        String languages = opt(body, "languages");
        long listeners = longVal(body, "listeners");
        double avgHours = doubleVal(body, "avg_hours");
        long latency = longVal(body, "latency_ms");
        String status = opt(body, "status").isEmpty() ? "Healthy" : opt(body, "status");
        Long id = jdbc.queryForObject(
            "INSERT INTO regional_circles (region, languages, listeners, avg_hours, latency_ms, status) VALUES (?,?,?,?,?,?) RETURNING id",
            Long.class, region, languages, listeners, avgHours, latency, status);
        return Map.of("ok", true, "id", id == null ? 0 : id);
    }

    @PostMapping("/royalties")
    public Map<String, Object> createRoyalty(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                             @RequestBody Map<String, Object> body) {
        requireAdmin(key);
        String label = req(body, "label");
        if (label.isEmpty()) throw new IllegalArgumentException("label required");
        long streams = longVal(body, "streams");
        double payout = doubleVal(body, "payout");
        String tax = opt(body, "tax_status");
        Long id = jdbc.queryForObject(
            "INSERT INTO royalty_agreements (label, streams, payout, tax_status, status) VALUES (?,?,?,?,'Pending') RETURNING id",
            Long.class, label, streams, payout, tax);
        return Map.of("ok", true, "id", id == null ? 0 : id);
    }

    private static String req(Map<String, Object> body, String key) {
        return opt(body, key);
    }

    private static String opt(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) return "";
        String v = String.valueOf(body.get(key)).trim();
        return v.length() > 200 ? v.substring(0, 200) : v;
    }

    private static long longVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) return 0L;
        try {
            return (long) Double.parseDouble(String.valueOf(body.get(key)).trim());
        } catch (Exception e) {
            return 0L;
        }
    }

    private static double doubleVal(Map<String, Object> body, String key) {
        if (body == null || body.get(key) == null) return 0D;
        try {
            return Double.parseDouble(String.valueOf(body.get(key)).trim());
        } catch (Exception e) {
            return 0D;
        }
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
