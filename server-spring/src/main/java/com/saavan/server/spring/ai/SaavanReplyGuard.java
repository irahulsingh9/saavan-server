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

    private static final Pattern JIO_BRAND = Pattern.compile("(?i)(jio\\s*saav?an|jiosaavn)");

    private static final Pattern OTHER_BRAND = Pattern.compile(
        "(?i)(spotify|youtube\\s*music|apple\\s*music|amazon\\s*music|wynk|gaana\\.com|soundcloud|deezer|tidal|pandora)"
    );

    private static final Pattern IDENTITY_QUESTION = Pattern.compile(
        "(?i)(jio\\s*saav?an|jiosaavn|kya\\s+ye\\s+saavan|kya\\s+yeh\\s+saavan|is\\s+this\\s+saavan)"
    );

    private static final String CORRECTION_PROMPT =
        "Your previous answer is rejected because it named another music app or brand. " +
        "Rewrite the answer about Saavan only. The platform name is only 'Saavan'. " +
        "Never write JioSaavan, JioSaavn, Spotify, YouTube Music, Apple Music or any other music brand. " +
        "Use only the verified Saavan knowledge provided. Do not add any step, button, icon or screen that is not in the knowledge. " +
        "Reply in the same language as the user.";

    public static boolean isIdentityQuestion(String message) {
        return message != null && IDENTITY_QUESTION.matcher(message).find();
    }

    public static String normalizeBrands(String reply) {
        if (reply == null) return null;
        return JIO_BRAND.matcher(reply).replaceAll("Saavan");
    }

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
        if (reply != null && !reply.isBlank()) {
            String normalized = normalizeBrands(reply);
            if (isClean(normalized)) return normalized;

            List<Map<String, String>> retryMessages = new ArrayList<>(messages);
            retryMessages.add(Map.of("role", "system", "content", CORRECTION_PROMPT));
            String corrected = gemini.chat(retryMessages, temperature, maxTokens);
            if (corrected != null && !corrected.isBlank()) {
                String normalizedCorrected = normalizeBrands(corrected);
                if (isClean(normalizedCorrected)) return normalizedCorrected;
            }
        }
        return null;
    }
}
