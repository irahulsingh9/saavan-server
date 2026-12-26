package com.saavan.server.micronaut.otp;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

class OtpServiceTest {

    private static final String PHONE = "+919000000001";
    private static final String OTP = "123456";
    private static final String SALT = "test-salt";

    private PreparedStatement statement;
    private ResultSet resultSet;
    private OtpService service;

    @BeforeEach
    void setUp() throws Exception {
        Connection connection = mock(Connection.class);
        statement = mock(PreparedStatement.class);
        resultSet = mock(ResultSet.class);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        when(statement.executeQuery()).thenReturn(resultSet);
        when(resultSet.next()).thenReturn(true);
        service = new OtpService(() -> connection);
    }

    private void stubRow(String otp, int attempts, boolean verified, LocalDateTime expires) throws Exception {
        when(resultSet.getLong("id")).thenReturn(7L);
        when(resultSet.getString("otp_hash")).thenReturn(sha256(SALT + otp));
        when(resultSet.getString("salt")).thenReturn(SALT);
        when(resultSet.getTimestamp("expires_at")).thenReturn(Timestamp.valueOf(expires));
        when(resultSet.getInt("attempts")).thenReturn(attempts);
        when(resultSet.getBoolean("verified")).thenReturn(verified);
    }

    @Test
    void requestOtpInsertsRowAndReturnsExpiresIn() throws Exception {
        Map<String, Object> res = service.requestOtp(PHONE);

        assertEquals(Map.of("expiresIn", 300), res);
        verify(statement).executeUpdate();
    }

    @Test
    void verifyOtpWithCorrectCodeReturnsToken() throws Exception {
        stubRow(OTP, 0, false, LocalDateTime.now().plusMinutes(5));

        Map<String, Object> res = service.verifyOtp(PHONE, OTP);

        String token = (String) res.get("token");
        assertNotNull(token);
        assertFalse(token.isBlank());
        verify(statement, times(4)).executeUpdate();
    }

    @Test
    void verifyOtpWithWrongCodeThrowsInvalidAndCountsAttempt() throws Exception {
        stubRow(OTP, 0, false, LocalDateTime.now().plusMinutes(5));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, "000000"));

        assertEquals("Invalid OTP", ex.getMessage());
        verify(statement, times(1)).executeUpdate();
    }

    @Test
    void verifyOtpWithExpiredCodeThrows() throws Exception {
        stubRow(OTP, 0, false, LocalDateTime.now().minusMinutes(1));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("OTP expired", ex.getMessage());
        verify(statement, never()).executeUpdate();
    }

    @Test
    void verifyOtpWithTooManyAttemptsThrows() throws Exception {
        stubRow(OTP, 5, false, LocalDateTime.now().plusMinutes(5));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("Too many attempts", ex.getMessage());
        verify(statement, never()).executeUpdate();
    }

    @Test
    void verifyOtpWhenAlreadyVerifiedThrows() throws Exception {
        stubRow(OTP, 0, true, LocalDateTime.now().plusMinutes(5));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("Already verified", ex.getMessage());
    }

    @Test
    void verifyOtpWithoutRequestThrows() throws Exception {
        when(resultSet.next()).thenReturn(false);

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("No OTP request", ex.getMessage());
    }

    private static String sha256(String input) {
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
