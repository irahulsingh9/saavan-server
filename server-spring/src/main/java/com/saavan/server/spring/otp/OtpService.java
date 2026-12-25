package com.saavan.server.spring.otp;

import com.saavan.server.spring.sms.SmsSender;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

@Service
public class OtpService {

    private final JdbcTemplate jdbc;
    private final SmsSender sms;

    public OtpService(JdbcTemplate jdbc, SmsSender sms) {
        this.jdbc = jdbc;
        this.sms = sms;
    }

    public Map<String, Object> requestOtp(String phone) {
        String otp = String.format("%06d", (int) (Math.random() * 1000000));
        String salt = UUID.randomUUID().toString();
        String hash = sha256(salt + otp);
        LocalDateTime expires = LocalDateTime.now().plusMinutes(5);

        jdbc.update(
            "INSERT INTO otp_requests (phone, otp_hash, salt, expires_at) VALUES (?,?,?,?)",
            phone, hash, salt, Timestamp.valueOf(expires));

        Long id = jdbc.queryForObject(
            "SELECT id FROM otp_requests WHERE phone=? ORDER BY id DESC LIMIT 1", Long.class, phone);

        sms.send(phone, "Your Saavan OTP is " + otp + ". Valid for 5 minutes.");

        return Map.of("requestId", id, "expiresIn", 300);
    }

    public Map<String, Object> verifyOtp(String phone, String otp) {
        var rows = jdbc.queryForList(
            "SELECT id, otp_hash, salt, expires_at, attempts, verified FROM otp_requests WHERE phone=? ORDER BY id DESC LIMIT 1",
            phone);
        if (rows.isEmpty()) throw new IllegalArgumentException("No OTP request found");

        Map<String, Object> r = rows.get(0);
        long id = ((Number) r.get("id")).longValue();
        String hash = (String) r.get("otp_hash");
        String salt = (String) r.get("salt");
        Timestamp expTs = (Timestamp) r.get("expires_at");
        int attempts = ((Number) r.get("attempts")).intValue();
        boolean verified = (Boolean) r.get("verified");

        if (verified) throw new IllegalStateException("Already verified");
        if (expTs.toLocalDateTime().isBefore(LocalDateTime.now())) throw new IllegalStateException("OTP expired");
        if (attempts >= 5) throw new IllegalStateException("Too many attempts");

        jdbc.update("UPDATE otp_requests SET attempts = attempts + 1 WHERE id = ?", id);

        if (!sha256(salt + otp).equals(hash)) {
            throw new IllegalArgumentException("Invalid OTP");
        }

        jdbc.update("UPDATE otp_requests SET verified = TRUE WHERE id = ?", id);

        jdbc.update("INSERT INTO users (phone) VALUES (?) ON CONFLICT (phone) DO NOTHING", phone);

        String token = UUID.randomUUID().toString();
        jdbc.update("INSERT INTO sessions (token, phone, expires_at) VALUES (?,?,?)",
            token, phone, Timestamp.valueOf(LocalDateTime.now().plusDays(7)));

        return Map.of("token", token);
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(input.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
