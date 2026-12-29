package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class SaavanKnowledgeService {

    private static final Set<String> STOPWORDS = Set.of(
        "what", "when", "where", "which", "who", "why", "how", "does", "do", "did", "can", "could",
        "should", "would", "you", "your", "me", "my", "mine", "the", "and", "for", "with", "about",
        "please", "tell", "this", "that", "these", "those", "there", "here", "from", "into", "have",
        "has", "was", "were", "will", "are", "is", "it", "its", "to", "of", "in", "on", "at", "a",
        "an", "or", "if", "not", "but", "saavan", "music",
        // Hinglish stop words
        "kya", "hai", "ka", "ki", "ke", "ko", "mein", "se", "kaise", "kar", "karo", "karna",
        "batao", "bata", "he", "hain", "tha", "thi", "aur", "par", "ek", "ye", "yeh", "wo", "woh",
        "mujhe", "mera", "meri", "apna", "apne", "kuch", "koi"
    );

    private static final Map<String, String> SYNONYMS = Map.ofEntries(
        Map.entry("gaana", "song"),
        Map.entry("gana", "song"),
        Map.entry("geet", "song"),
        Map.entry("sangeet", "music"),
        Map.entry("sunna", "play"),
        Map.entry("suno", "play"),
        Map.entry("bajao", "play"),
        Map.entry("chalu", "play"),
        Map.entry("band", "stop"),
        Map.entry("roko", "stop"),
        Map.entry("pasand", "favorite"),
        Map.entry("favourite", "favorite"),
        Map.entry("liked", "favorite"),
        Map.entry("like", "favorite"),
        Map.entry("bhasha", "language"),
        Map.entry("madad", "help"),
        Map.entry("sahayata", "help"),
        Map.entry("dikkat", "problem"),
        Map.entry("samajh", "problem"),
        Map.entry("kharab", "problem")
    );

    private final JdbcTemplate jdbc;

    public SaavanKnowledgeService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public String relevantContext(String message) {
        if (message == null || message.isBlank()) return "";
        String lower = message.toLowerCase();
        Set<String> tokens = tokenize(lower);
        if (tokens.isEmpty()) return "";

        List<Map<String, Object>> rows;
        try {
            rows = jdbc.queryForList("SELECT category, title, content FROM ai_knowledge ORDER BY id");
        } catch (Exception e) {
            return "";
        }

        List<Scored> scored = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String title = String.valueOf(row.get("title")).toLowerCase();
            String content = String.valueOf(row.get("content")).toLowerCase();
            String category = String.valueOf(row.get("category")).toLowerCase();
            int score = 0;
            for (String token : tokens) {
                if (containsWord(title, token)) score += 4;
                if (containsWord(category, token)) score += 4;
                if (containsWord(content, token)) score += 1;
            }
            if (score > 0) {
                scored.add(new Scored(score, "- " + row.get("title") + ": " + row.get("content")));
            }
        }
        if (scored.isEmpty()) return "";

        scored.sort((a, b) -> Integer.compare(b.score, a.score));
        int limit = Math.min(3, scored.size());
        List<String> selected = new ArrayList<>();
        for (int i = 0; i < limit; i++) selected.add(scored.get(i).text);
        return "Verified Saavan knowledge. Answer ONLY from these facts. Do not add any step, button, icon, menu, screen, price or feature that is not written here:\n" + String.join("\n", selected);
    }

    private static Set<String> tokenize(String message) {
        Set<String> tokens = new HashSet<>();
        String clean = message.replaceAll("[\\p{Punct}]", " ");
        for (String raw : clean.split("\\s+")) {
            String w = raw.trim();
            if (w.length() < 3) continue;
            if (STOPWORDS.contains(w)) continue;
            w = SYNONYMS.getOrDefault(w, w);
            if (w.length() < 3 || STOPWORDS.contains(w)) continue;
            tokens.add(w);
        }
        return tokens;
    }

    private static boolean containsWord(String haystack, String word) {
        int idx = 0;
        while (true) {
            int found = haystack.indexOf(word, idx);
            if (found < 0) return false;
            boolean leftOk = found == 0 || !Character.isLetterOrDigit(haystack.charAt(found - 1));
            int end = found + word.length();
            boolean rightOk = end >= haystack.length() || !Character.isLetterOrDigit(haystack.charAt(end));
            if (leftOk && rightOk) return true;
            idx = found + 1;
        }
    }

    private static class Scored {
        final int score;
        final String text;
        Scored(int score, String text) {
            this.score = score;
            this.text = text;
        }
    }
}
