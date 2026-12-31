package com.saavan.server.spring.otp;

import com.saavan.server.spring.admin.AdminService;
import com.saavan.server.spring.security.AuditService;
import com.saavan.server.spring.security.TokenService;
import com.saavan.server.spring.sms.SmsSender;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
public class OtpService {

    private static final SecureRandom RANDOM = new SecureRandom();
    public static final int RESEND_COOLDOWN_SECONDS = 60;
    private static final int OTP_TTL_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 5;

    private final JdbcTemplate jdbc;
    private final SmsSender sms;
    private final TokenService tokens;
    private final AuditService audit;
    private final AdminService admin;
    private final byte[] hmacKey;

    public OtpService(JdbcTemplate jdbc, SmsSender sms, TokenService tokens, AuditService audit,
                      AdminService admin,
                      @Value("${saavan.otp.hmac-key}") String hmacKey) {
        this.jdbc = jdbc;
        this.sms = sms;
        this.tokens = tokens;
        this.audit = audit;
        this.admin = admin;
        this.hmacKey = hmacKey.getBytes(StandardCharsets.UTF_8);
    }

    public Map<String, Object> requestOtp(String phone, String ip) {
        Timestamp last = jdbc.queryForObject(
            "SELECT MAX(created_at) FROM otp_requests WHERE phone = ?", Timestamp.class, phone);
        if (last != null && last.toLocalDateTime().isAfter(LocalDateTime.now().minusSeconds(RESEND_COOLDOWN_SECONDS))) {
            audit.log(phone, "otp_cooldown_blocked", null, ip);
            throw new IllegalStateException("please wait before requesting a new OTP");
        }

        String otp = String.format("%06d", RANDOM.nextInt(1_000_000));
        String salt = UUID.randomUUID().toString();
        String hash = hmacSha256(salt + otp);
        LocalDateTime expires = LocalDateTime.now().plusMinutes(OTP_TTL_MINUTES);

        Long id = jdbc.queryForObject(
            "INSERT INTO otp_requests (phone, otp_hash, salt, expires_at) VALUES (?,?,?,?) RETURNING id",
            Long.class, phone, hash, salt, Timestamp.valueOf(expires));

        sms.send(phone, "Your Saavan OTP is " + otp + ". Valid for 5 minutes.");
        audit.log(phone, "otp_requested", null, ip);

        // In demo/no-SMS mode, expose the OTP in the response so phone login works end-to-end.
        boolean showOtp = "true".equalsIgnoreCase(
            System.getProperty("saavan.sms.showOtp",
                System.getenv().getOrDefault("SAAVAN_SMS_SHOW_OTP", "false")));
        if (showOtp) {
            return Map.of("requestId", id, "expiresIn", OTP_TTL_MINUTES * 60, "otp", otp);
        }
        return Map.of("requestId", id, "expiresIn", OTP_TTL_MINUTES * 60);
    }

    public Map<String, Object> verifyOtp(String phone, String otp, String ip) {
        return verifyOtp(phone, otp, ip, null);
    }

    public Map<String, Object> verifyOtp(String phone, String otp, String ip, Long requestId) {
        // When requestId is provided, bind verification to that OTP request to reduce replay/confusion.
        // Otherwise fall back to latest request for backward compatibility with existing clients.
        var rows = (requestId == null)
            ? jdbc.queryForList(
                "SELECT id, otp_hash, salt, expires_at, attempts, verified FROM otp_requests WHERE phone=? ORDER BY id DESC LIMIT 1",
                phone)
            : jdbc.queryForList(
                "SELECT id, otp_hash, salt, expires_at, attempts, verified FROM otp_requests WHERE id=? AND phone=?",
                requestId, phone);
        if (rows.isEmpty()) throw new IllegalArgumentException("No OTP request found");

        Map<String, Object> r = rows.get(0);
        long id = ((Number) r.get("id")).longValue();
        String hash = (String) r.get("otp_hash");
        String salt = (String) r.get("salt");
        Timestamp expTs = (Timestamp) r.get("expires_at");
        int attempts = ((Number) r.get("attempts")).intValue();
        boolean verified = (Boolean) r.get("verified");

        if (verified) throw new IllegalStateException("Already verified");
        if (expTs.toLocalDateTime().isBefore(LocalDateTime.now())) {
            audit.log(phone, "otp_expired", null, ip);
            throw new IllegalStateException("OTP expired");
        }
        if (attempts >= MAX_ATTEMPTS) {
            audit.log(phone, "otp_locked", null, ip);
            throw new IllegalStateException("Too many attempts");
        }

        // Count attempt before comparison so failed guesses cannot be replayed for free.
        int updated = jdbc.update(
            "UPDATE otp_requests SET attempts = attempts + 1 WHERE id = ? AND verified = FALSE AND attempts < ?",
            id, MAX_ATTEMPTS);
        if (updated != 1) {
            audit.log(phone, "otp_race_blocked", null, ip);
            throw new IllegalStateException("OTP not valid");
        }

        if (!MessageDigest.isEqual(
                hmacSha256(salt + otp).getBytes(StandardCharsets.UTF_8),
                hash.getBytes(StandardCharsets.UTF_8))) {
            audit.log(phone, "otp_failed", null, ip);
            throw new IllegalArgumentException("Invalid OTP");
        }

        // One-time consume atomically: only the first successful verify wins.
        int consumed = jdbc.update(
            "UPDATE otp_requests SET verified = TRUE WHERE id = ? AND verified = FALSE",
            id);
        if (consumed != 1) {
            audit.log(phone, "otp_replay_blocked", null, ip);
            throw new IllegalStateException("Already verified");
        }
        jdbc.update("INSERT INTO users (phone) VALUES (?) ON CONFLICT (phone) DO NOTHING", phone);

        Map<String, Object> result = tokens.issue(phone);
        audit.log(phone, "otp_verified", null, ip);
        admin.recordEvent(phone, "login", "phone_otp");
        return result;
    }

    private String hmacSha256(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(hmacKey, "HmacSHA256"));
            byte[] b = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
