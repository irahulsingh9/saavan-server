package com.saavan.server.spring.ai;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Guards Saavan AI replies so they only talk about Saavan and never mention other music brands.
 */
public final class SaavanReplyGuard {

    private SaavanReplyGuard() {
    }

    private static final Pattern OTHER_BRAND = Pattern.compile(
        "(?i)(jio\\s*saav?an|jiosaavn|spotify|youtube\\s*music|apple\\s*music|amazon\\s*music|wynk|gaana\\.com|soundcloud|deezer|tidal|pandora)"
    );

    private static final String CORRECTION_PROMPT =
        "Your previous answer is rejected because it named another music app or brand. " +
        "Rewrite the answer about Saavan only. The platform name is only 'Saavan'. " +
        "Never write JioSaavan, JioSaavn, Spotify, YouTube Music, Apple Music or any other music brand, " +
        "not even to say Saavan is different from them. " +
        "If the user asked whether this is another app, reply only that this is Saavan, " +
        "a self-hosted music platform built by Rahul Singh. " +
        "Use only verified Saavan facts and reply in the same language as the user.";

    public static boolean isClean(String reply) {
        return reply == null || !OTHER_BRAND.matcher(reply).find();
    }

    /**
     * Returns a clean AI reply, retries once with a strict correction, or returns null
     * so the caller can use the verified Saavan rule responder.
     */
    public static String generateValidated(GeminiService gemini, List<Map<String, String>> messages,
                                           double temperature, int maxTokens) {
        String reply = gemini.chat(messages, temperature, maxTokens);
        if (reply != null && !reply.isBlank() && isClean(reply)) {
            return reply;
        }
        if (reply != null && !reply.isBlank()) {
            List<Map<String, String>> retryMessages = new ArrayList<>(messages);
            retryMessages.add(Map.of("role", "system", "content", CORRECTION_PROMPT));
            String corrected = gemini.chat(retryMessages, temperature, maxTokens);
            if (corrected != null && !corrected.isBlank() && isClean(corrected)) {
                return corrected;
            }
        }
        return null;
    }
}
