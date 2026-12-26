package com.saavan.server.spring.security;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class TokenService {

    private static final SecureRandom RANDOM = new SecureRandom();
    public static final long REFRESH_TTL_SECONDS = 30L * 24 * 60 * 60;

    private final JdbcTemplate jdbc;
    private final JwtService jwt;
    private final AuditService audit;

    public TokenService(JdbcTemplate jdbc, JwtService jwt, AuditService audit) {
        this.jdbc = jdbc;
        this.jwt = jwt;
        this.audit = audit;
    }

    @Transactional
    public Map<String, Object> issue(String phone) {
        String refresh = newRefreshToken();
        UUID family = UUID.randomUUID();
        insert(phone, sha256(refresh), family, LocalDateTime.now().plusSeconds(REFRESH_TTL_SECONDS));
        return tokenResponse(phone, refresh);
    }

    @Transactional
    public Map<String, Object> refresh(String rawToken) {
        String hash = sha256(rawToken);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT id, phone, family_id, expires_at, revoked FROM refresh_tokens WHERE token_hash = ?", hash);
        if (rows.isEmpty()) {
            throw new UnauthorizedException("invalid refresh token");
        }
        Map<String, Object> r = rows.get(0);
        long id = ((Number) r.get("id")).longValue();
        String phone = (String) r.get("phone");
        UUID family = toUuid(r.get("family_id"));
        Timestamp expiresAt = (Timestamp) r.get("expires_at");
        boolean revoked = Boolean.TRUE.equals(r.get("revoked"));

        if (revoked) {
            jdbc.update("UPDATE refresh_tokens SET revoked = TRUE, revoked_reason = ? WHERE family_id = ?", "reuse_detected", family);
            audit.log(phone, "refresh_reuse_detected", null, null);
            throw new UnauthorizedException("refresh token reuse detected");
        }
        if (expiresAt.toLocalDateTime().isBefore(LocalDateTime.now())) {
            throw new UnauthorizedException("refresh token expired");
        }

        jdbc.update("UPDATE refresh_tokens SET revoked = TRUE, revoked_reason = ? WHERE id = ?", "rotated", id);
        String next = newRefreshToken();
        insert(phone, sha256(next), family, LocalDateTime.now().plusSeconds(REFRESH_TTL_SECONDS));
        audit.log(phone, "token_refreshed", null, null);
        return tokenResponse(phone, next);
    }

    @Transactional
    public void revokeFamilyByToken(String rawToken) {
        String hash = sha256(rawToken);
        List<Map<String, Object>> rows = jdbc.queryForList(
            "SELECT family_id, phone FROM refresh_tokens WHERE token_hash = ?", hash);
        if (rows.isEmpty()) {
            return;
        }
        Object phone = rows.get(0).get("phone");
        UUID family = toUuid(rows.get(0).get("family_id"));
        jdbc.update("UPDATE refresh_tokens SET revoked = TRUE, revoked_reason = ? WHERE family_id = ?", "logout", family);
        audit.log(phone == null ? null : phone.toString(), "logout", null, null);
    }

    @Transactional
    public int revokeAllForPhone(String phone) {
        int revoked = jdbc.update(
            "UPDATE refresh_tokens SET revoked = TRUE, revoked_reason = ? WHERE phone = ? AND revoked = FALSE",
            "logout_all", phone);
        audit.log(phone, "logout_all", "revoked=" + revoked, null);
        return revoked;
    }

    private void insert(String phone, String tokenHash, UUID family, LocalDateTime expires) {
        jdbc.update(
            "INSERT INTO refresh_tokens (phone, token_hash, family_id, expires_at) VALUES (?,?,?,?)",
            phone, tokenHash, family, Timestamp.valueOf(expires));
    }

    private Map<String, Object> tokenResponse(String phone, String refreshToken) {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("accessToken", jwt.issueAccessToken(phone));
        m.put("refreshToken", refreshToken);
        m.put("tokenType", "Bearer");
        m.put("expiresIn", JwtService.ACCESS_TTL_SECONDS);
        return m;
    }

    private static UUID toUuid(Object o) {
        if (o instanceof UUID u) return u;
        return UUID.fromString(o.toString());
    }

    private static String newRefreshToken() {
        byte[] b = new byte[32];
        RANDOM.nextBytes(b);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    public static String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
