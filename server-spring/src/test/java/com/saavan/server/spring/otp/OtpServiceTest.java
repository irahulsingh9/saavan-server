package com.saavan.server.spring.otp;

import com.saavan.server.spring.admin.AdminService;
import com.saavan.server.spring.security.AuditService;
import com.saavan.server.spring.security.TokenService;
import com.saavan.server.spring.sms.SmsSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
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
    private static final String HMAC_KEY = "test-hmac-key";
    private static final String IP = "127.0.0.1";

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private SmsSender sms;

    @Mock
    private TokenService tokens;

    @Mock
    private AuditService audit;

    @Mock
    private AdminService admin;

    private OtpService service;

    @BeforeEach
    void setUp() {
        service = new OtpService(jdbc, sms, tokens, audit, admin, HMAC_KEY);
    }

    @Test
    void requestOtpInsertsRowAndSendsSixDigitOtp() {
        when(jdbc.queryForObject(anyString(), eq(Timestamp.class), any(Object[].class))).thenReturn(null);
        when(jdbc.queryForObject(startsWith("INSERT INTO otp_requests"), eq(Long.class), any(Object[].class))).thenReturn(42L);

        Map<String, Object> result = service.requestOtp(PHONE, IP);

        assertEquals(Map.of("requestId", 42L, "expiresIn", 300), result);
        verify(jdbc).queryForObject(startsWith("INSERT INTO otp_requests"), eq(Long.class), eq(PHONE), anyString(), anyString(), any(Timestamp.class));
        verify(sms).send(eq(PHONE), matches("Your Saavan OTP is \\d{6}\\. Valid for 5 minutes\\."));
        verify(audit).log(eq(PHONE), eq("otp_requested"), isNull(), eq(IP));
    }

    @Test
    void requestOtpWithinCooldownIsBlocked() {
        when(jdbc.queryForObject(anyString(), eq(Timestamp.class), any(Object[].class)))
            .thenReturn(Timestamp.valueOf(LocalDateTime.now().minusSeconds(10)));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.requestOtp(PHONE, IP));

        assertEquals("please wait before requesting a new OTP", ex.getMessage());
        verify(jdbc, never()).queryForObject(startsWith("INSERT INTO otp_requests"), eq(Long.class), any(Object[].class));
        verifyNoInteractions(sms);
    }

    @Test
    void verifyOtpWithCorrectCodeReturnsTokens() {
        Map<String, Object> tokenPair = Map.of(
            "accessToken", "access-1",
            "refreshToken", "refresh-1",
            "tokenType", "Bearer",
            "expiresIn", 900L);
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().plusMinutes(5))));
        when(jdbc.update(anyString(), any(Object[].class))).thenReturn(1);
        when(tokens.issue(PHONE)).thenReturn(tokenPair);

        Map<String, Object> result = service.verifyOtp(PHONE, OTP, IP);

        assertEquals(tokenPair, result);
        verify(jdbc).update(startsWith("UPDATE otp_requests SET verified = TRUE"), eq(7L));
        verify(jdbc).update(startsWith("INSERT INTO users"), eq(PHONE));
        verify(tokens).issue(PHONE);
        verify(audit).log(eq(PHONE), eq("otp_verified"), isNull(), eq(IP));
    }

    @Test
    void verifyOtpWithWrongCodeThrowsInvalidAndCountsAttempt() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().plusMinutes(5))));

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, "000000", IP));

        assertEquals("Invalid OTP", ex.getMessage());
        verify(jdbc).update(startsWith("UPDATE otp_requests SET attempts = attempts + 1"), eq(7L));
        verify(tokens, never()).issue(anyString());
        verify(audit).log(eq(PHONE), eq("otp_failed"), isNull(), eq(IP));
    }

    @Test
    void verifyOtpWithExpiredCodeThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, false, LocalDateTime.now().minusMinutes(1))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP, IP));

        assertEquals("OTP expired", ex.getMessage());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
        verify(audit).log(eq(PHONE), eq("otp_expired"), isNull(), eq(IP));
    }

    @Test
    void verifyOtpWithTooManyAttemptsThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 5, false, LocalDateTime.now().plusMinutes(5))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP, IP));

        assertEquals("Too many attempts", ex.getMessage());
        verify(jdbc, never()).update(anyString(), any(Object[].class));
    }

    @Test
    void verifyOtpWhenAlreadyVerifiedThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class)))
            .thenReturn(List.of(row(OTP, 0, true, LocalDateTime.now().plusMinutes(5))));

        IllegalStateException ex = assertThrows(IllegalStateException.class,
            () -> service.verifyOtp(PHONE, OTP, IP));

        assertEquals("Already verified", ex.getMessage());
    }

    @Test
    void verifyOtpWithoutRequestThrows() {
        when(jdbc.queryForList(anyString(), any(Object[].class))).thenReturn(List.of());

        IllegalArgumentException ex = assertThrows(IllegalArgumentException.class,
            () -> service.verifyOtp(PHONE, OTP, IP));

        assertEquals("No OTP request found", ex.getMessage());
    }

    private static Map<String, Object> row(String otp, int attempts, boolean verified, LocalDateTime expires) {
        Map<String, Object> r = new HashMap<>();
        r.put("id", 7L);
        r.put("otp_hash", hmac(SALT + otp));
        r.put("salt", SALT);
        r.put("expires_at", Timestamp.valueOf(expires));
        r.put("attempts", attempts);
        r.put("verified", verified);
        return r;
    }

    private static String hmac(String input) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(HMAC_KEY.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] b = mac.doFinal(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte x : b) sb.append(String.format("%02x", x));
            return sb.toString();
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
    }
}
