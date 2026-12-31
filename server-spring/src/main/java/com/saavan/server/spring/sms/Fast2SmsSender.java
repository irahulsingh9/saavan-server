package com.saavan.server.spring.sms;

import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;

public class Fast2SmsSender implements SmsSender {
    private final String apiKey;
    private final String senderId;
    private final HttpClient http = HttpClient.newHttpClient();

    public Fast2SmsSender(String apiKey) {
        this(apiKey, System.getenv("FAST2SMS_SENDER_ID") == null ? "SAVMUS" : System.getenv("FAST2SMS_SENDER_ID"));
    }

    public Fast2SmsSender(String apiKey, String senderId) {
        this.apiKey = apiKey;
        this.senderId = (senderId == null || senderId.isBlank()) ? "SAVMUS" : senderId.trim();
    }

    @Override
    public void send(String phone, String message) {
        try {
            String numbers = phone.replaceAll("[^0-9]", "");
            if (numbers.startsWith("91") && numbers.length() == 12) {
                // keep as is
            } else if (numbers.length() == 10) {
                numbers = "91" + numbers;
            }
            String body = "route=q&message=" + URLEncoder.encode(message, StandardCharsets.UTF_8)
                    + "&language=unicode&flash=0&numbers=" + numbers
                    + "&sender_id=" + URLEncoder.encode(senderId, StandardCharsets.UTF_8);
            HttpRequest req = HttpRequest.newBuilder()
                    .uri(URI.create("https://www.fast2sms.com/dev/bulkV2"))
                    .header("authorization", apiKey)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(body))
                    .build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            System.out.println("Fast2SMS response: " + res.body());
        } catch (Exception e) {
            System.err.println("Fast2SMS send failed: " + e.getMessage());
        }
    }
}