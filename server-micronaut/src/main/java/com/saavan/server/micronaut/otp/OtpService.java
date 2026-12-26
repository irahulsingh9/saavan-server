package com.saavan.server.micronaut.otp;

import com.saavan.server.micronaut.sms.ConsoleSmsSender;
import com.saavan.server.micronaut.sms.SmppSmsSender;
import com.saavan.server.micronaut.sms.SmsSender;

import java.security.MessageDigest;
import java.sql.*;
import java.time.LocalDateTime;
import java.util.Map;
import java.util.UUID;

public class OtpService {
    @FunctionalInterface
    interface ConnectionOpener {
        Connection open() throws SQLException;
    }

    private static final String JDBC_URL = "jdbc:postgresql://127.0.0.1:5432/saavan";
    private static final String USER = "postgres";
    private static final String PASS = "saavanpass";

    private final ConnectionOpener connectionOpener;

    public OtpService() {
        this(OtpService::openConnection);
    }

    OtpService(ConnectionOpener connectionOpener) {
        this.connectionOpener = connectionOpener;
    }

    private static Connection openConnection() throws SQLException {
        try { Class.forName("org.postgresql.Driver"); } catch (ClassNotFoundException e) { throw new SQLException("postgres driver not found", e); }
        SQLException last = null;
        for (int i = 0; i < 5; i++) {
            try {
                DriverManager.setLoginTimeout(5);
                return DriverManager.getConnection(JDBC_URL, USER, PASS);
            } catch (SQLException e) {
                last = e;
                try { Thread.sleep(200L * (i + 1)); } catch (InterruptedException ie) { Thread.currentThread().interrupt(); break; }
            }
        }
        throw last;
    }

    private Connection conn() throws SQLException {
        return connectionOpener.open();
    }

    private SmsSender sender() {
        if ("smpp".equalsIgnoreCase(System.getProperty("sms.provider", "console"))) return new SmppSmsSender();
        return new ConsoleSmsSender();
    }

    public Map<String, Object> requestOtp(String phone) throws Exception {
        String otp = String.format("%06d", (int) (Math.random() * 1000000));
        String salt = UUID.randomUUID().toString();
        String hash = sha256(salt + otp);
        LocalDateTime exp = LocalDateTime.now().plusMinutes(5);
        try (Connection c = conn()) {
            PreparedStatement ps = c.prepareStatement(
                "INSERT INTO otp_requests (phone, otp_hash, salt, expires_at) VALUES (?,?,?,?)");
            ps.setString(1, phone); ps.setString(2, hash); ps.setString(3, salt);
            ps.setTimestamp(4, Timestamp.valueOf(exp)); ps.executeUpdate();
        }
        sender().send(phone, "Your Saavan OTP is " + otp + ". Valid for 5 minutes.");
        return Map.of("expiresIn", 300);
    }

    public Map<String, Object> verifyOtp(String phone, String otp) throws Exception {
        try (Connection c = conn()) {
            PreparedStatement ps = c.prepareStatement(
                "SELECT id, otp_hash, salt, expires_at, attempts, verified FROM otp_requests WHERE phone=? ORDER BY id DESC LIMIT 1");
            ps.setString(1, phone);
            ResultSet rs = ps.executeQuery();
            if (!rs.next()) throw new IllegalArgumentException("No OTP request");
            long id = rs.getLong("id");
            String hash = rs.getString("otp_hash");
            String salt = rs.getString("salt");
            Timestamp expTs = rs.getTimestamp("expires_at");
            int attempts = rs.getInt("attempts");
            boolean verified = rs.getBoolean("verified");
            if (verified) throw new IllegalStateException("Already verified");
            if (expTs.toLocalDateTime().isBefore(LocalDateTime.now())) throw new IllegalStateException("OTP expired");
            if (attempts >= 5) throw new IllegalStateException("Too many attempts");

            PreparedStatement upd = c.prepareStatement("UPDATE otp_requests SET attempts = attempts + 1 WHERE id = ?");
            upd.setLong(1, id); upd.executeUpdate();

            if (!sha256(salt + otp).equals(hash)) throw new IllegalArgumentException("Invalid OTP");

            PreparedStatement v = c.prepareStatement("UPDATE otp_requests SET verified = TRUE WHERE id = ?");
            v.setLong(1, id); v.executeUpdate();

            PreparedStatement u = c.prepareStatement("INSERT INTO users (phone) VALUES (?) ON CONFLICT (phone) DO NOTHING");
            u.setString(1, phone); u.executeUpdate();

            String token = UUID.randomUUID().toString();
            PreparedStatement s = c.prepareStatement("INSERT INTO sessions (token, phone, expires_at) VALUES (?,?,?)");
            s.setString(1, token); s.setString(2, phone); s.setTimestamp(3, Timestamp.valueOf(LocalDateTime.now().plusDays(7)));
            s.executeUpdate();
            return Map.of("token", token);
        }
    }

    private String sha256(String input) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] b = md.digest(input.getBytes());
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) { throw new RuntimeException(e); }
    }
}
