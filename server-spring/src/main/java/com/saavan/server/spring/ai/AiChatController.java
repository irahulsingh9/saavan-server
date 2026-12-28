package com.saavan.server.spring.ai;

import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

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
        String title = body == null ? null : String.valueOf(body.getOrDefault("title", "New conversation"));
        long id = chatService.ensureConversation(phone, null, title);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("title", title == null || title.isBlank() ? "New conversation" : title);
        return out;
    }

    @GetMapping("/conversations")
    public Map<String, Object> listConversations(@AuthenticationPrincipal Jwt jwt) {
        String phone = requirePhone(jwt);
        return Map.of("conversations", chatService.listConversations(phone));
    }

    @GetMapping("/conversations/{id}/messages")
    public Map<String, Object> listMessages(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        String phone = requirePhone(jwt);
        return Map.of("messages", chatService.listMessages(phone, id));
    }

    @DeleteMapping("/conversations/{id}")
    public Map<String, Object> deleteConversation(@AuthenticationPrincipal Jwt jwt, @PathVariable long id) {
        String phone = requirePhone(jwt);
        chatService.deleteConversation(phone, id);
        return Map.of("deleted", true);
    }

    @PostMapping("/chat")
    public Map<String, Object> chat(@AuthenticationPrincipal Jwt jwt,
                                    @RequestBody Map<String, Object> body,
                                    @RequestHeader(value = "X-Guest-Id", required = false) String guestId) {
        String phone;
        RateLimiter limiter;
        if (jwt != null && jwt.getSubject() != null) {
            phone = jwt.getSubject();
            limiter = userLimiter;
        } else {
            phone = guestId == null || guestId.isBlank() ? "guest" : "guest:" + guestId.trim();
            limiter = guestLimiter;
        }
        if (!limiter.allow(phone)) {
            throw new RateLimitException("too many requests, try later");
        }

        String message = body == null ? "" : String.valueOf(body.getOrDefault("message", ""));
        if (message.isBlank()) {
            throw new IllegalArgumentException("message is required");
        }
        Long conversationId = null;
        if (body != null && body.get("conversationId") != null) {
            try {
                conversationId = Long.parseLong(String.valueOf(body.get("conversationId")));
            } catch (NumberFormatException ignored) {
                conversationId = null;
            }
        }

        SaavanChatService.ChatResult result = chatService.chat(phone, conversationId, message);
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
                                        @RequestBody Map<String, Object> body) {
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
        String feedback = body.get("feedback") == null ? null : String.valueOf(body.get("feedback"));
        if (feedback != null && feedback.length() > 1000) feedback = feedback.substring(0, 1000);
        jdbc.update(
            "INSERT INTO ai_feedback (phone, conversation_id, message_id, rating, feedback) VALUES (?, ?, ?, ?, ?)",
            phone, conversationId, messageId, rating, feedback);
        return Map.of("saved", true);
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
