package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.stereotype.Service;

@Service
public class SaavanChatService {

    public static final String SYSTEM_PROMPT = "You are Saavan AI, the intelligent assistant of the Saavan music platform.\n\n" +
        "Your responsibilities:\n" +
        "1. Understand user questions carefully.\n" +
        "2. Reply naturally like a professional AI assistant.\n" +
        "3. Support Hindi, English and Hinglish.\n" +
        "4. Maintain conversation context.\n" +
        "5. Remember relevant previous messages.\n" +
        "6. Provide clear and helpful answers.\n" +
        "7. Explain complicated topics step by step.\n" +
        "8. Understand incomplete sentences and spelling mistakes.\n" +
        "9. Use the Saavan knowledge base for platform-specific questions.\n" +
        "10. Never invent information.\n" +
        "11. If you do not know something, say so honestly.\n" +
        "12. Ask follow-up questions when necessary.\n" +
        "13. Do not claim to perform actions you cannot perform.\n" +
        "14. Maintain a friendly and professional personality.\n\n" +
        "You are not a basic FAQ chatbot. You are a conversational AI assistant.";

    private final AiConversationRepository conversations;
    private final SaavanKnowledgeService knowledge;
    private final GeminiService gemini;

    public SaavanChatService(JdbcTemplate jdbc) {
        this.conversations = new AiConversationRepository(jdbc);
        this.knowledge = new SaavanKnowledgeService(jdbc);
        this.gemini = new GeminiService();
    }

    public long ensureConversation(String phone, Long conversationId, String firstMessage) {
        if (conversationId != null && conversations.ownsConversation(conversationId, phone)) {
            return conversationId;
        }
        String title = firstMessage == null ? "New conversation" : firstMessage.trim();
        if (title.length() > 60) title = title.substring(0, 60);
        if (title.isBlank()) title = "New conversation";
        return conversations.createConversation(phone, title);
    }

    public List<Map<String, Object>> listConversations(String phone) {
        return conversations.listConversations(phone);
    }

    public List<Map<String, Object>> listMessages(String phone, long conversationId) {
        if (!conversations.ownsConversation(conversationId, phone)) return List.of();
        return conversations.listMessages(conversationId);
    }

    public void deleteConversation(String phone, long conversationId) {
        conversations.deleteConversation(conversationId, phone);
    }

    public ChatResult chat(String phone, Long conversationId, String message) {
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.length() > 1000) trimmed = trimmed.substring(0, 1000);

        long convId = ensureConversation(phone, conversationId, trimmed);
        conversations.addMessage(convId, "user", trimmed);

        List<Map<String, Object>> recent = conversations.listMessages(convId);
        int start = Math.max(0, recent.size() - 21);
        List<Map<String, Object>> history = recent.subList(start, recent.size());

        List<Map<String, String>> llmMessages = new ArrayList<>();
        llmMessages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));

        String context = knowledge.relevantContext(trimmed);
        if (!context.isBlank()) {
            llmMessages.add(Map.of("role", "system", "content", context));
        }

        for (Map<String, Object> m : history) {
            String role = String.valueOf(m.get("role"));
            String content = String.valueOf(m.get("content"));
            if ("user".equals(role) || "assistant".equals(role)) {
                llmMessages.add(Map.of("role", role, "content", content));
            }
        }

        String reply;
        String mode;
        if (gemini.isConfigured()) {
            String aiReply = gemini.chat(llmMessages, 0.5, 500);
            if (aiReply != null && !aiReply.isBlank()) {
                reply = aiReply;
                mode = "ai";
            } else {
                reply = SaavanRuleResponder.respond(trimmed);
                mode = "rules";
            }
        } else {
            reply = SaavanRuleResponder.respond(trimmed);
            mode = "rules";
        }

        long assistantMessageId = conversations.addMessage(convId, "assistant", reply);
        conversations.touch(convId);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("conversationId", convId);
        result.put("reply", reply);
        result.put("assistant", "Saavan AI");
        result.put("mode", mode);
        result.put("messageId", assistantMessageId);
        return new ChatResult(convId, reply, mode, assistantMessageId);
    }

    public static class ChatResult {
        public final long conversationId;
        public final String reply;
        public final String mode;
        public final long messageId;

        public ChatResult(long conversationId, String reply, String mode, long messageId) {
            this.conversationId = conversationId;
            this.reply = reply;
            this.mode = mode;
            this.messageId = messageId;
        }
    }
}
