package com.saavan.server.spring.ai;

import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.client.RestTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;

import java.time.Duration;
import java.util.List;
import java.util.Map;

public class GeminiService {

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.trim().isEmpty()) return v.trim();
        }
        return "";
    }

    private static final String API_KEY = firstNonBlank(
        System.getenv("GEMINI_API_KEY"),
        System.getenv("SAAVAN_AI_API_KEY"),
        System.getenv("OPENAI_API_KEY")
    );

    private static final String MODEL = firstNonBlank(
        System.getenv("GEMINI_MODEL"),
        System.getenv("SAAVAN_AI_MODEL"),
        "gemini-flash-lite-latest"
    );

    private static final String BASE_URL = resolveBaseUrl();

    private static String resolveBaseUrl() {
        String configured = firstNonBlank(
            System.getenv("GEMINI_API_URL"),
            System.getenv("SAAVAN_AI_URL")
        );
        if (!configured.isEmpty()) return configured;
        if (MODEL.toLowerCase().startsWith("gemini")) {
            return "https://generativelanguage.googleapis.com/v1beta/openai";
        }
        if (!API_KEY.isEmpty()) {
            return "https://api.openai.com";
        }
        return "";
    }

    static {
        System.out.println("[saavan-ai] base=" + BASE_URL + " model=" + MODEL + " keyPresent=" + (!API_KEY.isEmpty()));
    }

    private final RestTemplate restTemplate = createRestTemplate();

    private static RestTemplate createRestTemplate() {
        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) Duration.ofSeconds(10).toMillis());
        factory.setReadTimeout((int) Duration.ofSeconds(30).toMillis());
        return new RestTemplate(factory);
    }

    public boolean isConfigured() {
        return !BASE_URL.isEmpty() && !API_KEY.isEmpty();
    }

    public String chat(List<Map<String, String>> messages, double temperature, int maxTokens) {
        if (!isConfigured()) return null;
        String url = completionsUrl(BASE_URL);
        try {
            Map<String, Object> body = new java.util.LinkedHashMap<>();
            body.put("model", MODEL);
            body.put("messages", messages);
            body.put("max_tokens", maxTokens);
            body.put("temperature", temperature);

            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.setBearerAuth(API_KEY);
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(body, headers);

            ResponseEntity<Map> response = restTemplate.postForEntity(url, entity, Map.class);
            if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                Object choicesObj = response.getBody().get("choices");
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
            }
        } catch (Exception e) {
            System.err.println("[saavan-ai] request failed (" + url + "): " + e.getClass().getSimpleName() + ": " + e.getMessage());
        }
        return null;
    }

    private static String completionsUrl(String base) {
        String trimmed = base.endsWith("/") ? base.substring(0, base.length() - 1) : base;
        if (trimmed.endsWith("/chat/completions")) return trimmed;
        if (trimmed.endsWith("/v1")) return trimmed + "/chat/completions";
        if (trimmed.endsWith("/openai")) return trimmed + "/chat/completions";
        return trimmed + "/v1/chat/completions";
    }
}
