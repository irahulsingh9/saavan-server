package com.saavan.server.spring.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.time.Instant;

@Service
public class StreamUrlSigner {

    public static final long DEFAULT_TTL_SECONDS = 300;

    private final byte[] secret;

    public StreamUrlSigner(@Value("${saavan.security.stream-secret:dev-stream-secret-change-me}") String secret) {
        this.secret = secret.getBytes(StandardCharsets.UTF_8);
    }

    public String sign(long trackId, long expiresEpochSeconds) {
        return hmacHex(trackId + ":" + expiresEpochSeconds);
    }

    public boolean isValid(long trackId, Long expires, String sig) {
        if (expires == null || sig == null || sig.isBlank()) {
            return false;
        }
        long now = Instant.now().getEpochSecond();
        if (expires < now) {
            return false;
        }
        if (expires > now + DEFAULT_TTL_SECONDS + 60) {
            return false;
        }
        String expected = sign(trackId, expires);
        return MessageDigest.isEqual(
            expected.getBytes(StandardCharsets.UTF_8),
            sig.getBytes(StandardCharsets.UTF_8));
    }

    private String hmacHex(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(secret, "HmacSHA256"));
            byte[] b = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new IllegalStateException("could not sign stream url", e);
        }
    }
}
