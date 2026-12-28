package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class SaavanKnowledgeService {

    private final JdbcTemplate jdbc;

    public SaavanKnowledgeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String relevantContext(String message) {
        if (message == null || message.isBlank()) return "";
        String lower = message.toLowerCase();
        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList("SELECT category, title, content FROM ai_knowledge ORDER BY id");
        } catch (Exception e) {
            return "";
        }
        List<String> selected = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String title = String.valueOf(row.get("title"));
            String content = String.valueOf(row.get("content"));
            String category = String.valueOf(row.get("category"));
            String haystack = (title + " " + content + " " + category).toLowerCase();
            if (isRelevant(lower, haystack)) {
                selected.add("- " + title + ": " + content);
            }
        }
        if (selected.isEmpty()) return "";
        return "Verified Saavan knowledge:\n" + String.join("\n", selected);
    }

    private boolean isRelevant(String message, String haystack) {
        String[] words = message.split("[^a-z0-9]+");
        for (String w : words) {
            if (w.length() < 4) continue;
            if (haystack.contains(w)) return true;
        }
        // Broad fallback for common platform terms.
        for (String key : new String[]{"saavan", "music", "playlist", "login", "otp", "download", "settings", "admin", "privacy", "website"}) {
            if (message.contains(key) && haystack.contains(key)) return true;
        }
        return false;
    }
}
