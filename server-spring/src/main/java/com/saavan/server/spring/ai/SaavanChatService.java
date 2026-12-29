package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class SaavanChatService {

    public static final String SYSTEM_PROMPT = "You are Saavan AI, the intelligent assistant of the Saavan music platform.\n\n" +
        "Your responsibilities:\n" +
        "1. Understand user questions carefully.\n" +
        "2. Reply naturally like a professional AI assistant.\n" +
        "3. Support Hindi, English and Hinglish. Reply in the same language and style as the user.\n" +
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

    private static final int MAX_MESSAGE_CHARS = 2000;
    private static final int MAX_HISTORY_MESSAGES = 20;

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

    public boolean ownsConversation(String phone, long conversationId) {
        return conversations.ownsConversation(conversationId, phone);
    }

    public boolean ownsMessage(String phone, long messageId, Long conversationId) {
        return conversations.ownsMessage(messageId, phone, conversationId);
    }

    public boolean deleteConversation(String phone, long conversationId) {
        return conversations.deleteConversation(conversationId, phone) > 0;
    }

    public ChatResult chat(String phone, Long conversationId, String message, List<Map<String, String>> clientHistory) {
        String trimmed = message == null ? "" : message.trim();
        if (trimmed.length() > MAX_MESSAGE_CHARS) trimmed = trimmed.substring(0, MAX_MESSAGE_CHARS);

        // Anonymous chat without a guest id stays stateless: no shared memory between users.
        if (phone == null || phone.isBlank()) {
            List<Map<String, String>> llmMessages = new ArrayList<>();
            llmMessages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
            String context = knowledge.relevantContext(trimmed);
            if (!context.isBlank()) {
                llmMessages.add(Map.of("role", "system", "content", context));
            }
            appendClientHistory(llmMessages, clientHistory);
            llmMessages.add(Map.of("role", "user", "content", trimmed));
            String reply = generateReply(llmMessages, trimmed);
            return new ChatResult(null, reply, lastMode, null);
        }

        long convId = ensureConversation(phone, conversationId, trimmed);
        conversations.addMessage(convId, "user", trimmed);

        List<Map<String, Object>> recent = conversations.listRecentMessages(convId, MAX_HISTORY_MESSAGES + 1);

        List<Map<String, String>> llmMessages = new ArrayList<>();
        llmMessages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));

        String context = knowledge.relevantContext(trimmed);
        if (!context.isBlank()) {
            llmMessages.add(Map.of("role", "system", "content", context));
        }

        for (Map<String, Object> m : recent) {
            String role = String.valueOf(m.get("role"));
            String content = String.valueOf(m.get("content"));
            if ("user".equals(role) || "assistant".equals(role)) {
                if (content.length() > MAX_MESSAGE_CHARS) content = content.substring(0, MAX_MESSAGE_CHARS);
                llmMessages.add(Map.of("role", role, "content", content));
            }
        }

        String reply = generateReply(llmMessages, trimmed);
        String mode = lastMode;
        long assistantMessageId = conversations.addMessage(convId, "assistant", reply);
        conversations.touch(convId);
        return new ChatResult(convId, reply, mode, assistantMessageId);
    }

    private String lastMode = "rules";

    private String generateReply(List<Map<String, String>> llmMessages, String userMessage) {
        if (gemini.isConfigured()) {
            String aiReply = gemini.chat(llmMessages, 0.5, 600);
            if (aiReply != null && !aiReply.isBlank()) {
                lastMode = "ai";
                return aiReply;
            }
        }
        lastMode = "rules";
        return SaavanRuleResponder.respond(userMessage);
    }

    private static void appendClientHistory(List<Map<String, String>> target, List<Map<String, String>> history) {
        if (history == null || history.isEmpty()) return;
        int start = Math.max(0, history.size() - MAX_HISTORY_MESSAGES);
        for (int i = start; i < history.size(); i++) {
            Map<String, String> item = history.get(i);
            if (item == null) continue;
            String role = item.get("role");
            String content = item.get("content");
            if (content == null || content.isBlank()) continue;
            if (!"user".equals(role) && !"assistant".equals(role)) continue;
            if (content.length() > MAX_MESSAGE_CHARS) content = content.substring(0, MAX_MESSAGE_CHARS);
            target.add(Map.of("role", role, "content", content));
        }
    }

    public static class ChatResult {
        public final Long conversationId;
        public final String reply;
        public final String mode;
        public final Long messageId;

        public ChatResult(Long conversationId, String reply, String mode, Long messageId) {
            this.conversationId = conversationId;
            this.reply = reply;
            this.mode = mode;
            this.messageId = messageId;
        }
    }
}
