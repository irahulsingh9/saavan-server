package com.saavan.server.spring.site;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Public website backend: content served from the database and visit tracking. */
@RestController
public class SiteController {

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper;

    public SiteController(JdbcTemplate jdbc, ObjectMapper mapper) {
        this.jdbc = jdbc;
        this.mapper = mapper;
    }

    @GetMapping("/api/site/content")
    public Map<String, Object> content() {
        Map<String, Object> sections = new LinkedHashMap<>();
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT key, value FROM site_content ORDER BY key");
        for (Map<String, Object> row : rows) {
            String key = String.valueOf(row.get("key"));
            String value = row.get("value") == null ? "" : String.valueOf(row.get("value"));
            try {
                sections.put(key, mapper.readValue(value, Object.class));
            } catch (Exception e) {
                sections.put(key, value);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("sections", sections);
        out.put("generatedAt", java.time.Instant.now().toString());
        return out;
    }

    @GetMapping("/api/site/prereg/count")
    public Map<String, Object> preregCount() {
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", total == null ? 0L : total);
        return out;
    }

    @PostMapping("/api/site/preregister")
    public Map<String, Object> preregister(@RequestBody(required = false) Map<String, Object> body) {
        String name = body == null || body.get("name") == null ? "" : String.valueOf(body.get("name")).trim();
        String rawPhone = body == null || body.get("phone") == null ? "" : String.valueOf(body.get("phone")).trim();
        String phone = rawPhone.replaceAll("[^0-9]", "");
        if (phone.length() > 10 && phone.length() <= 13) phone = phone.substring(phone.length() - 10);
        if (name.length() < 2) throw new IllegalArgumentException("Please enter your name");
        if (name.length() > 120) name = name.substring(0, 120);
        if (!phone.matches("[0-9]{10}")) throw new IllegalArgumentException("Please enter a 10-digit mobile number");
        Long id = jdbc.queryForObject(
            "INSERT INTO pre_registrations (name, phone) VALUES (?, ?) " +
            "ON CONFLICT (phone) DO UPDATE SET name = EXCLUDED.name RETURNING id",
            Long.class, name, phone);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM pre_registrations", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("id", id == null ? 0L : id);
        out.put("count", total == null ? 0L : total);
        return out;
    }

    @PostMapping("/api/site/visit")
    public Map<String, Object> visit(@RequestBody(required = false) Map<String, Object> body,
                                     HttpServletRequest req) {
        String path = body == null || body.get("path") == null ? "/" : String.valueOf(body.get("path")).trim();
        if (path.isEmpty()) path = "/";
        if (path.length() > 200) path = path.substring(0, 200);
        String ref = req.getHeader("Referer");
        if (ref != null && ref.length() > 300) ref = ref.substring(0, 300);
        jdbc.update("INSERT INTO site_visits (path, referrer) VALUES (?,?)", path, ref);
        Long total = jdbc.queryForObject("SELECT COUNT(*) FROM site_visits", Long.class);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("visits", total == null ? 0L : total);
        return out;
    }
}
