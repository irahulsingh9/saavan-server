package com.saavan.server.spring.ai;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
public class SaavanChatService {

    public static final String SYSTEM_PROMPT = "You are Saavan AI, the assistant of the Saavan Music platform.\n\n" +
        "Saavan is a free, open-source, self-hosted music server, built by Rahul Singh. " +
        "Users run it on their own server and stream their own music collection. It has no ads, no tracking and no third-party accounts.\n\n" +
        "Platform name rule: the platform name is only 'Saavan'. In every reply, write only 'Saavan'. " +
        "Never write JioSaavan, JioSaavn, Jio Saavan, Spotify, YouTube Music, Apple Music, Amazon Music, Wynk or any other music app name, even as a comparison or in a negative sentence. " +
        "If the user asks whether this is another app, reply only: 'Yeh Saavan hai, Rahul Singh dwara banaya gaya self-hosted music platform.'\n\n" +
        "Strict rules you must always follow:\n" +
        "1. Talk only about Saavan. Do not mention, compare or give steps for any other app or brand.\n" +
        "2. Use only the verified Saavan facts given in this prompt and in the 'Verified Saavan knowledge' context.\n" +
        "3. Do not invent features, menus, buttons, prices, offers, songs, artists, release dates or steps that are not in the verified knowledge.\n" +
        "3a. For how-to questions (playlist, playback, favorites, library, downloads, settings, login, account, privacy, admin, website), copy the exact steps from the verified knowledge. Do not add extra steps, menus, icons or screens.\n" +
        "4. If the verified knowledge does not contain the answer, say that you do not have exact verified details about that part, and share only the related Saavan facts you do know.\n" +
        "5. Never guess a screen name or menu path. For playlist questions, the verified path is: open Library, tap Create Playlist, enter a name, then add tracks with the + button on a track.\n" +
        "6. Reply in the same language and style as the user: Hindi, English or Hinglish.\n" +
        "7. Use conversation context to answer follow-up questions. Remember earlier messages.\n" +
        "8. Keep answers clear, helpful and friendly. Explain steps in order.\n" +
        "9. Understand incomplete sentences and spelling mistakes.\n" +
        "10. Do not claim to perform actions you cannot perform.\n" +
        "11. If you are not sure, say so honestly and ask a short follow-up question.\n\n" +
        "You are a conversational assistant, not a basic FAQ chatbot. Answer only about Saavan and its verified facts.";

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
            if (SaavanReplyGuard.isIdentityQuestion(trimmed)) {
                return new ChatResult(null, SaavanRuleResponder.respond(trimmed), "rules", null);
            }
            List<Map<String, String>> llmMessages = new ArrayList<>();
            llmMessages.add(Map.of("role", "system", "content", SYSTEM_PROMPT));
            String context = knowledge.relevantContext(trimmed);
            if (!context.isBlank()) {
                llmMessages.add(Map.of("role", "system", "content", context));
            }
            appendClientHistory(llmMessages, clientHistory);
            llmMessages.add(Map.of("role", "user", "content", trimmed));
            Generated generated = generateReply(llmMessages, trimmed);
            return new ChatResult(null, generated.reply, generated.mode, null);
        }

        long convId = ensureConversation(phone, conversationId, trimmed);
        conversations.addMessage(convId, "user", trimmed);

        if (SaavanReplyGuard.isIdentityQuestion(trimmed)) {
            String verified = SaavanRuleResponder.respond(trimmed);
            long assistantMessageId = conversations.addMessage(convId, "assistant", verified);
            conversations.touch(convId);
            return new ChatResult(convId, verified, "rules", assistantMessageId);
        }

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

        Generated generated = generateReply(llmMessages, trimmed);
        long assistantMessageId = conversations.addMessage(convId, "assistant", generated.reply);
        conversations.touch(convId);
        return new ChatResult(convId, generated.reply, generated.mode, assistantMessageId);
    }

    /** Reply text plus which engine produced it (kept local so concurrent chats never share state). */
    private static final class Generated {
        final String reply;
        final String mode;
        Generated(String reply, String mode) { this.reply = reply; this.mode = mode; }
    }

    private Generated generateReply(List<Map<String, String>> llmMessages, String userMessage) {
        if (gemini.isConfigured()) {
            String aiReply = SaavanReplyGuard.generateValidated(gemini, llmMessages, 0.2, 600);
            if (aiReply != null && !aiReply.isBlank()) {
                return new Generated(aiReply, "ai");
            }
        }
        return new Generated(SaavanRuleResponder.respond(userMessage), "rules");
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
