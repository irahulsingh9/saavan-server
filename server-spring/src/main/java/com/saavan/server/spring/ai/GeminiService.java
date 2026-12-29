package com.saavan.server.spring.ai;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestClientResponseException;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

public class GeminiService {

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static final List<String> API_KEYS = resolveApiKeys();

    private static List<String> resolveApiKeys() {
        LinkedHashSet<String> keys = new LinkedHashSet<>();
        for (String name : new String[] {"SAAVAN_AI_API_KEY", "GEMINI_API_KEY", "OPENAI_API_KEY"}) {
            String value = System.getenv(name);
            if (value != null && !value.trim().isEmpty()) keys.add(value.trim());
        }
        return List.copyOf(keys);
    }

    private static final String MODEL = firstNonBlank(
        System.getenv("SAAVAN_AI_MODEL"),
        System.getenv("GEMINI_MODEL"),
        "gemini-3.5-flash-lite"
    );

    // Older aliases (for example gemini-flash-lite-latest) can be retired by Google.
    // If the configured model is not accepted, try these current models in order.
    private static final List<String> GEMINI_FALLBACK_MODELS = List.of(
        "gemini-3.5-flash-lite",
        "gemini-3.8-flash",
        "gemini-3.1-flash-lite"
    );

    private static final String BASE_URL = resolveBaseUrl();

    private static String resolveBaseUrl() {
        String configured = firstNonBlank(
            System.getenv("SAAVAN_AI_URL"),
            System.getenv("GEMINI_API_URL")
        );
        if (!configured.isEmpty()) return configured;
        if (MODEL.toLowerCase().startsWith("gemini")) {
            return "https://generativelanguage.googleapis.com/v1beta/openai";
        }
        if (!API_KEYS.isEmpty()) {
            return "https://api.openai.com";
        }
        return "";
    }

    static {
        System.out.println("[saavan-ai] base=" + BASE_URL + " model=" + MODEL + " keyPresent=" + (!API_KEYS.isEmpty()) + " keys=" + API_KEYS.size());
    }

    private final RestTemplate restTemplate = createRestTemplate();

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(30).toMillis());
        return new RestTemplate(factory);
    }

    public static volatile String lastError = "";

    public static String debugInfo() {
        StringBuilder keyInfo = new StringBuilder();
        for (String name : new String[] {"SAAVAN_AI_API_KEY", "GEMINI_API_KEY", "OPENAI_API_KEY"}) {
            String value = System.getenv(name);
            if (keyInfo.length() > 0) keyInfo.append(',');
            keyInfo.append(name).append('=').append(value == null ? "null" : String.valueOf(value.trim().length()));
        }
        return "base=" + BASE_URL + " model=" + MODEL + " envLengths=[" + keyInfo + "] lastError=" + lastError;
    }

    public boolean isConfigured() {
        return !BASE_URL.isEmpty() && !API_KEYS.isEmpty();
    }

    public String chat(List<Map<String, String>> messages, double temperature, int maxTokens) {
        if (!isConfigured()) return null;
        String url = completionsUrl(BASE_URL);

        for (String apiKey : API_KEYS) {
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        for (String model : candidateModels()) {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("model", model);
            body.put("messages", messages);
            body.put("max_tokens", maxTokens);
            body.put("temperature", temperature);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            for (int attempt = 1; attempt <= 2; attempt++) {
                try {
                    ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
                    if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                        String text = extractReply(response.getBody());
                        if (text != null) { lastError = ""; return text; }
                        lastError = "model=" + model + " response had no reply text";
                        System.err.println("[saavan-ai] " + lastError);
                    }
                    break;
                } catch (RestClientResponseException e) {
                    int status = e.getStatusCode().value();
                    String detail = e.getResponseBodyAsString();
                    if (detail.length() > 300) detail = detail.substring(0, 300);
                    lastError = "model=" + model + " HTTP " + status + ": " + detail;
                    System.err.println("[saavan-ai] model=" + model + " HTTP " + status + " (try " + attempt + "): " + detail);
                    String lowerDetail = detail.toLowerCase();
                    if (status == 401 || status == 403) {
                        // Bad or missing key/permission: try the next configured key.
                        break;
                    }
                    if (status == 400 || status == 404) {
                        // Bad request for this model (retired/unsupported payload): try the next model.
                        System.err.println("[saavan-ai] trying next model after HTTP " + status);
                        break;
                    }
                    // 429 or 5xx: one short retry.
                } catch (Exception e) {
                    String detail = String.valueOf(e.getMessage());
                    if (detail.length() > 300) detail = detail.substring(0, 300);
                    lastError = "model=" + model + " " + e.getClass().getSimpleName() + ": " + detail;
                    System.err.println("[saavan-ai] model=" + model + " request failed (try " + attempt + ") ("
                        + url + "): " + e.getClass().getSimpleName() + ": " + detail);
                }
                if (attempt == 1) {
                    try {
                        Thread.sleep(500);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        return null;
                    }
                }
            }
        }
        }
        return null;
    }

    @SuppressWarnings("unchecked")
    private static String extractReply(Map<?, ?> body) {
        Object choicesObj = body.get("choices");
        if (choicesObj instanceof List<?> choices && !choices.isEmpty()) {
            Object first = choices.get(0);
            if (first instanceof Map<?, ?> choice) {
                Object msgObj = choice.get("message");
                if (msgObj instanceof Map<?, ?> msgMap) {
                    Object content = msgMap.get("content");
                    if (content != null) {
                        String text = String.valueOf(content).trim();
                        if (!text.isBlank()) return text;
                    }
                }
            }
        }
        return null;
    }

    private static Set<String> candidateModels() {
        Set<String> models = new LinkedHashSet<>();
        models.add(MODEL);
        if (MODEL.toLowerCase().startsWith("gemini")) {
            models.addAll(GEMINI_FALLBACK_MODELS);
        }
        return models;
    }

    private static String completionsUrl(String base) {
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        if (trimmed.endsWith("/chat/completions")) return trimmed;
        if (trimmed.endsWith("/v1")) return trimmed + "/chat/completions";
        if (trimmed.endsWith("/openai")) return trimmed + "/chat/completions";
        return trimmed + "/v1/chat/completions";
    }
}
