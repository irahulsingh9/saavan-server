package com.saavan.server.spring.ai;

import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import com.saavan.server.spring.security.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/ai")
public class AiChatController {

    private final SaavanChatService chatService;
    private final JdbcTemplate jdbc;
    private final RateLimiter guestLimiter = new RateLimiter(30, 10 * 60 * 1000L);
    private final RateLimiter userLimiter = new RateLimiter(60, 10 * 60 * 1000L);

    public AiChatController(SaavanChatService chatService, JdbcTemplate jdbc) {
        this.chatService = chatService;
        this.jdbc = jdbc;
    }

    @PostMapping("/conversations")
    public Map<String, Object> createConversation(@AuthenticationPrincipal Jwt jwt,
                                                  @RequestBody(required = false) Map<String, Object> body) {
        String phone = requirePhone(jwt);
        String title = body == null || body.get("title") == null ? "New conversation" : String.valueOf(body.get("title"));
        title = title.trim();
        if (title.length() > 80) title = title.substring(0, 80);
        if (title.isBlank()) title = "New conversation";
        long id = chatService.ensureConversation(phone, null, title);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("title", title);
        return out;
    }

    @GetMapping("/conversations")
    public Map<String, Object> listConversations(@AuthenticationPrincipal Jwt jwt) {
        String phone = requirePhone(jwt);
        return Map.of("conversations", chatService.listConversations(phone));
    }

    @GetMapping("/conversations/{id}/messages")
    public ResponseEntity<Map<String, Object>> listMessages(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        String phone = requirePhone(jwt);
        if (!chatService.ownsConversation(phone, id)) {
            return notFound();
        }
        return ResponseEntity.ok(Map.of("messages", chatService.listMessages(phone, id)));
    }

    @DeleteMapping("/conversations/{id}")
    public ResponseEntity<Map<String, Object>> deleteConversation(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        String phone = requirePhone(jwt);
        if (!chatService.deleteConversation(phone, id)) {
            return notFound();
        }
        return ResponseEntity.ok(Map.of("deleted", true));
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@AuthenticationPrincipal Jwt jwt,
                                    @RequestBody(required = false) Map<String, Object> body,
                                    @RequestHeader(value = "X-Guest-Id", required = false) String guestId,
                                    HttpServletRequest request) {
        String phone;
        RateLimiter limiter;
        String limitKey;
        if (jwt != null && jwt.getSubject() != null && !jwt.getSubject().isBlank()) {
            phone = jwt.getSubject();
            limiter = userLimiter;
            limitKey = "user:" + phone;
        } else {
            String cleanGuestId = sanitizeGuestId(guestId);
            if (cleanGuestId.isEmpty()) {
                // No guest id: keep the request stateless so users never share chat memory.
                phone = null;
                limitKey = "anon:" + clientIp(request);
            } else {
                phone = "guest:" + cleanGuestId;
                limitKey = phone;
            }
            limiter = guestLimiter;
        }
        if (!limiter.allow(limitKey)) {
            throw new RateLimitException("too many requests, try later");
        }

        String message = body == null || body.get("message") == null ? "" : String.valueOf(body.get("message")).trim();
        if (message.isBlank()) {
            throw new IllegalArgumentException("message is required");
        }
        Long conversationId = body == null ? null : toLong(body.get("conversationId"));
        List<Map<String, String>> clientHistory = parseHistory(body == null ? null : body.get("history"));

        SaavanChatService.ChatResult result = chatService.chat(phone, conversationId, message, clientHistory);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("conversationId", result.conversationId);
        out.put("reply", result.reply);
        out.put("assistant", "Saavan AI");
        out.put("mode", result.mode);
        out.put("messageId", result.messageId);
        return out;
    }

    @PostMapping("/feedback")
    public Map<String, Object> feedback(@AuthenticationPrincipal Jwt jwt,
                                        @RequestBody(required = false) Map<String, Object> body) {
        String phone = requirePhone(jwt);
        if (body == null) throw new IllegalArgumentException("feedback is required");
        int rating;
        try {
            rating = Integer.parseInt(String.valueOf(body.getOrDefault("rating", "0")));
        } catch (NumberFormatException e) {
            rating = 0;
        }
        if (rating < -1 || rating > 1) {
            throw new IllegalArgumentException("rating must be -1, 0 or 1");
        }
        Long conversationId = toLong(body.get("conversationId"));
        Long messageId = toLong(body.get("messageId"));
        if (conversationId != null && !chatService.ownsConversation(phone, conversationId)) {
            throw new IllegalArgumentException("conversation not found");
        }
        if (messageId != null && !chatService.ownsMessage(phone, messageId, conversationId)) {
            throw new IllegalArgumentException("message not found");
        }
        String feedback = body.get("feedback") == null ? null : String.valueOf(body.get("feedback"));
        if (feedback != null && feedback.length() > 1000) feedback = feedback.substring(0, 1000);
        jdbc.update(
            "INSERT INTO ai_feedback (phone, conversation_id, message_id, rating, feedback) VALUES (?, ?, ?, ?, ?)",
            phone, conversationId, messageId, rating, feedback);
        return Map.of("saved", true);
    }

    private static ResponseEntity<Map<String, Object>> notFound() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND).body(Map.of("error", "conversation not found"));
    }

    private static String sanitizeGuestId(String guestId) {
        if (guestId == null) return "";
        String clean = guestId.trim().replaceAll("[^A-Za-z0-9_-]", "");
        if (clean.length() > 64) clean = clean.substring(0, 64);
        return clean;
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

    private static List<Map<String, String>> parseHistory(Object historyObj) {
        List<Map<String, String>> history = new ArrayList<>();
        if (!(historyObj instanceof List<?> list)) return history;
        int start = Math.max(0, list.size() - 20);
        for (int i = start; i < list.size(); i++) {
            Object item = list.get(i);
            if (!(item instanceof Map<?, ?> m)) continue;
            Object roleObj = m.get("role");
            Object contentObj = m.get("content");
            if (roleObj == null || contentObj == null) continue;
            String role = String.valueOf(roleObj);
            String content = String.valueOf(contentObj);
            if ((!"user".equals(role) && !"assistant".equals(role)) || content.isBlank()) continue;
            history.add(Map.of("role", role, "content", content));
        }
        return history;
    }

    private static Long toLong(Object value) {
        if (value == null) return null;
        try {
            return Long.parseLong(String.valueOf(value));
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private static String requirePhone(Jwt jwt) {
        if (jwt == null || jwt.getSubject() == null || jwt.getSubject().isBlank()) {
            throw new UnauthorizedException("authentication required");
        }
        return jwt.getSubject();
    }
}
