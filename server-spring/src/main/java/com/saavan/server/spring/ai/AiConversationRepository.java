package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

public class AiConversationRepository {

    private final JdbcTemplate jdbc;

    public AiConversationRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public long createConversation(String phone, String title) {
        return jdbc.queryForObject(
            "INSERT INTO ai_conversations (phone, title) VALUES (?, ?) RETURNING id",
            Long.class, phone, title == null || title.isBlank() ? "New conversation" : title);
    }

    public List<Map<String, Object>> listConversations(String phone) {
        return jdbc.queryForList(
            "SELECT id, title, created_at, updated_at FROM ai_conversations WHERE phone = ? ORDER BY updated_at DESC",
            phone);
    }

    public boolean ownsConversation(long conversationId, String phone) {
        Integer count = jdbc.queryForObject(
            "SELECT COUNT(*) FROM ai_conversations WHERE id = ? AND phone = ?",
            Integer.class, conversationId, phone);
        return count != null && count > 0;
    }

    public List<Map<String, Object>> listMessages(long conversationId) {
        return jdbc.queryForList(
            "SELECT id, role, content, created_at FROM ai_messages WHERE conversation_id = ? ORDER BY created_at ASC, id ASC",
            conversationId);
    }

    public List<Map<String, Object>> listRecentMessages(long conversationId, int limit) {
        return jdbc.queryForList(
            "SELECT id, role, content, created_at FROM (" +
                "SELECT id, role, content, created_at FROM ai_messages WHERE conversation_id = ? " +
                "ORDER BY created_at DESC, id DESC LIMIT ?" +
            ") recent ORDER BY created_at ASC, id ASC",
            conversationId, limit);
    }

    public long addMessage(long conversationId, String role, String content) {
        return jdbc.queryForObject(
            "INSERT INTO ai_messages (conversation_id, role, content) VALUES (?, ?, ?) RETURNING id",
            Long.class, conversationId, role, content);
    }

    public boolean ownsMessage(long messageId, String phone, Long conversationId) {
        Integer count;
        if (conversationId == null) {
            count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_messages m JOIN ai_conversations c ON c.id = m.conversation_id " +
                    "WHERE m.id = ? AND c.phone = ?",
                Integer.class, messageId, phone);
        } else {
            count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ai_messages m JOIN ai_conversations c ON c.id = m.conversation_id " +
                    "WHERE m.id = ? AND c.phone = ? AND m.conversation_id = ?",
                Integer.class, messageId, phone, conversationId);
        }
        return count != null && count > 0;
    }

    public void touch(long conversationId) {
        jdbc.update("UPDATE ai_conversations SET updated_at = NOW() WHERE id = ?", conversationId);
    }

    public int deleteConversation(long conversationId, String phone) {
        return jdbc.update("DELETE FROM ai_conversations WHERE id = ? AND phone = ?", conversationId, phone);
    }
}
