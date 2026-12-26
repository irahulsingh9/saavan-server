package com.saavan.server.spring.otp;

import com.saavan.server.spring.sms.SmsSender;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OtpServiceTest {

    private static final String PHONE = "+919000000001";
    private static final String SALT = "test-salt";
    private static final String OTP = "123456";

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private SmsSender sms;

    @InjectMocks
    private OtpService service;

    @Test
    void requestOtpInsertsRowAndSendsSixDigitOtp() {
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(jdbc.queryForObject(anyString(), eq(Long.class), any(Object[].class))).thenReturn(42L);

        Map<String, Object> result = service.requestOtp(PHONE);

        assertEquals(Map.of("requestId", 42L, "expiresIn", 300), result);
        verify(jdbc).update(startsWith("INSERT INTO otp_requests"), eq(PHONE), anyString(), anyString(), any(Timestamp.class));
        verify(sms).send(eq(PHONE), matches("Your Saavan OTP is \\d{6}\\. Valid for 5 minutes\\."));
    }

    @Test
    void verifyOtpWithCorrectCodeReturnsTokenAndStoresSession() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().plusMinutes(5))));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);

        Map<String, Object> result = service.verifyOtp(PHONE, OTP);

        String token = (String) result.get("token");
        assertNotNull(token);
        assertFalse(token.isBlank());
        verify(jdbc).update(startsWith("UPDATE otp_requests SET verified = TRUE"), eq(7L));
        verify(jdbc).update(startsWith("INSERT INTO users"), eq(PHONE));
        verify(jdbc).update(startsWith("INSERT INTO sessions"), eq(token), eq(PHONE), any(Timestamp.class));
    }

    @Test
    void verifyOtpWithWrongCodeThrowsInvalidAndCountsAttempt() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().plusMinutes(5))));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, "000000"));

        assertEquals("Invalid OTP", ex.getMessage());
        verify(jdbc).update(startsWith("UPDATE otp_requests SET attempts = attempts + 1"), eq(7L));
        verify(jdbc, never()).update(startsWith("UPDATE otp_requests SET verified = TRUE"), anyLong());
        verify(jdbc, never()).update(startsWith("INSERT INTO sessions"), anyString(), anyString(), any(Timestamp.class));
    }

    @Test
    void verifyOtpWithExpiredCodeThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().minusMinutes(1))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("OTP expired", ex.getMessage());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void verifyOtpWithTooManyAttemptsThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 5, false, LocalDateTime.now().plusMinutes(5))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("Too many attempts", ex.getMessage());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void verifyOtpWhenAlreadyVerifiedThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, true, LocalDateTime.now().plusMinutes(5))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("Already verified", ex.getMessage());
    }

    @Test
    void verifyOtpWithoutRequestThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, OTP));

        assertEquals("No OTP request found", ex.getMessage());
    }

    private static Map<String, Object> row(String otp, int attempts, boolean verified, LocalDateTime expires) {
        Map<String, Object> r = new HashMap<>();
        r.put("id", 7L);
        r.put("otp_hash", sha256(SALT + otp));
        r.put("salt", SALT);
        r.put("expires_at", Timestamp.valueOf(expires));
        r.put("attempts", attempts);
        r.put("verified", verified);
        return r;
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
