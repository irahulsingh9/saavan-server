package com.saavan.server.spring.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;

@Service
public class OAuthService {

    private static final Logger log = LoggerFactory.getLogger(OAuthService.class);

    private final ObjectMapper mapper;
    private final HttpClient http = HttpClient.newBuilder()
        .connectTimeout(Duration.ofSeconds(10))
        .followRedirects(HttpClient.Redirect.NORMAL)
        .build();

    @Value("${saavan.oauth.google-client-id:}")
    private String googleClientId;

    @Value("${saavan.oauth.facebook-app-id:}")
    private String facebookAppId;

    public OAuthService(ObjectMapper mapper) {
        this.mapper = mapper;
    }

    /**
     * Verifies a Google ID token and returns the user's email (or sub as fallback).
     * Throws IllegalArgumentException if verification fails.
     */
    public String verifyGoogle(String idToken) {
        if (idToken == null || idToken.isBlank()) {
            throw new IllegalArgumentException("missing google id token");
        }
        try {
            String url = "https://oauth2.googleapis.com/tokeninfo?id_token=" + enc(idToken);
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Google tokeninfo returned HTTP {}", res.statusCode());
                throw new IllegalArgumentException("invalid google token");
            }
            JsonNode node = mapper.readTree(res.body());
            String aud = node.path("aud").asText("");
            if (!googleClientId.isBlank() && !googleClientId.equals(aud)) {
                log.warn("Google token audience mismatch: {} vs {}", aud, googleClientId);
                throw new IllegalArgumentException("google token audience mismatch");
            }
            String email = node.path("email").asText("");
            if (email.isBlank()) {
                email = "google:" + node.path("sub").asText("");
            }
            if (email.isBlank() || email.equals("google:")) {
                throw new IllegalArgumentException("google token missing email");
            }
            // Ensure the email is verified
            if (!node.path("email_verified").asBoolean(false) && node.path("email_verified").asText("").equals("true")) {
                // ok
            }
            if (!node.path("email_verified").asBoolean(true)) {
                // Google returns email_verified as string "true"/"false" sometimes
                String ev = node.path("email_verified").asText("");
                if (!"true".equalsIgnoreCase(ev)) {
                    throw new IllegalArgumentException("google email not verified");
                }
            }
            return email;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Google token verification failed: {}", e.getMessage());
            throw new IllegalArgumentException("google token verification failed");
        }
    }

    /**
     * Verifies a Facebook access token and returns the user's email (or id as fallback).
     * Throws IllegalArgumentException if verification fails.
     */
    public String verifyFacebook(String accessToken) {
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("missing facebook access token");
        }
        try {
            String url = "https://graph.facebook.com/me?access_token=" + enc(accessToken)
                + "&fields=id,name,email";
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(10))
                .GET().build();
            HttpResponse<String> res = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (res.statusCode() / 100 != 2) {
                log.warn("Facebook graph returned HTTP {}", res.statusCode());
                throw new IllegalArgumentException("invalid facebook token");
            }
            JsonNode node = mapper.readTree(res.body());
            if (node.has("error")) {
                throw new IllegalArgumentException("facebook token error: " + node.path("error").path("message").asText(""));
            }
            String email = node.path("email").asText("");
            if (email.isBlank()) {
                email = "facebook:" + node.path("id").asText("");
            }
            if (email.isBlank() || email.equals("facebook:")) {
                throw new IllegalArgumentException("facebook token missing email/id");
            }
            return email;
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Facebook token verification failed: {}", e.getMessage());
            throw new IllegalArgumentException("facebook token verification failed");
        }
    }

    private static String enc(String s) {
        try {
            return java.net.URLEncoder.encode(s, java.nio.charset.StandardCharsets.UTF_8);
        } catch (Exception e) {
            return s;
        }
    }
}
