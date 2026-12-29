package com.saavan.server.spring.admin;

import com.saavan.server.spring.ai.GeminiService;
import com.saavan.server.spring.ai.SaavanChatService;
import com.saavan.server.spring.ai.SaavanKnowledgeService;
import com.saavan.server.spring.ai.SaavanRuleResponder;
import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import com.saavan.server.spring.security.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/assistant")
public class AssistantController {

    private final GeminiService gemini = new GeminiService();
    private final RateLimiter limiter = new RateLimiter(60, 10 * 60 * 1000L);
    private final JdbcTemplate jdbc;
    private final AdminService admin;

    public AssistantController(JdbcTemplate jdbc, AdminService admin) {
        this.jdbc = jdbc;
        this.admin = admin;
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@RequestBody(required = false) Map<String, Object> body,
                                    HttpServletRequest request) {
        if (!limiter.allow(clientIp(request))) {
            throw new RateLimitException("too many requests, try later");
        }
        String message = body == null || body.get("message") == null ? "" : String.valueOf(body.get("message")).trim();
        if (message.length() > 2000) message = message.substring(0, 2000);
        String reply = null;
        String mode = "rules";

        if (!message.isBlank() && gemini.isConfigured()) {
            List<Map<String, String>> messages = new ArrayList<>();
            messages.add(Map.of("role", "system", "content", SaavanChatService.SYSTEM_PROMPT));

            try {
                SaavanKnowledgeService knowledge = new SaavanKnowledgeService(jdbc);
                String context = knowledge.relevantContext(message);
                if (context != null && !context.isBlank()) {
                    messages.add(Map.of("role", "system", "content", context));
                }
            } catch (Exception ignored) {
            }

            Object historyObj = body == null ? null : body.get("history");
            if (historyObj instanceof List<?> history) {
                int start = Math.max(0, history.size() - 12);
                for (int i = start; i < history.size(); i++) {
                    Object item = history.get(i);
                    if (item instanceof Map<?, ?> m) {
                        Object roleObj = m.get("role");
                        Object contentObj = m.get("content");
                        String role = roleObj == null ? "" : String.valueOf(roleObj);
                        String content = contentObj == null ? "" : String.valueOf(contentObj);
                        if (content.length() > 2000) content = content.substring(0, 2000);
                        if (("user".equals(role) || "assistant".equals(role)) && !content.isBlank()) {
                            messages.add(Map.of("role", role, "content", content));
                        }
                    }
                }
            }

            messages.add(Map.of("role", "user", "content", message));
            String aiReply = gemini.chat(messages, 0.5, 600);
            if (aiReply != null && !aiReply.isBlank()) {
                reply = aiReply;
                mode = "ai";
            }
        }

        if (reply == null || reply.isBlank()) {
            reply = SaavanRuleResponder.respond(message);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reply", reply);
        out.put("assistant", "Saavan Virtual Assistant");
        out.put("mode", mode);
        return out;
    }

    private static String clientIp(HttpServletRequest request) {
        if (request == null) return "unknown";
        String forwarded = request.getHeader("X-Forwarded-For");
        if (forwarded != null && !forwarded.isBlank()) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        String ip = request.getRemoteAddr();
        return ip == null ? "unknown" : ip;
    }

    @GetMapping("/diag")
    public Map<String, Object> diag(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        if (!admin.isConfigured() || !admin.isAuthorized(key)) {
            throw new UnauthorizedException("admin authentication required");
        }
        return Map.of(
            "configured", gemini.isConfigured(),
            "info", GeminiService.debugInfo()
        );
    }

    @GetMapping("/topics")
    public Map<String, Object> topics() {
        return Map.of(
            "topics", List.of(
                "Music & Playback", "Playlists", "Favorites & Library", "Account & Profile",
                "Settings & Quality", "Search", "Privacy & Data", "Troubleshooting",
                "App Navigation", "Offline Downloads", "Subscription", "Developer Info"
            ),
            "faqs", List.of(
                Map.of("q", "How do I play music?", "a", "Tap any track in the list. Tap the play button to start. Use next/previous to navigate."),
                Map.of("q", "How do I create a playlist?", "a", "Go to Library -> Create Playlist. Give it a name, then add tracks."),
                Map.of("q", "How do I like a song?", "a", "Tap the heart icon next to any track. Liked songs appear in your Library."),
                Map.of("q", "How do I search for music?", "a", "Use the search bar at the top of the tracks screen. Search by title, artist, or album."),
                Map.of("q", "How do I change audio quality?", "a", "Go to Settings -> Streaming Quality. Choose Lossless, High, or Normal."),
                Map.of("q", "How do I delete my account?", "a", "Go to Profile -> Delete Account. This permanently removes all your data."),
                Map.of("q", "Is my data private?", "a", "Yes. Saavan stores your data on your own server. No third-party tracking or analytics."),
                Map.of("q", "Who made Saavan?", "a", "Saavan is built by Rahul Singh. It's open source under MIT license."),
                Map.of("q", "How do I download music for offline?", "a", "Long-press a track and select Download. Downloaded tracks are available offline."),
                Map.of("q", "Can I use Saavan without internet?", "a", "Downloaded tracks play offline. Streaming requires internet connection.")
            )
        );
    }
}
