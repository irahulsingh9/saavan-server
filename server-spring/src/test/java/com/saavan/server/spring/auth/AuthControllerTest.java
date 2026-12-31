package com.saavan.server.spring.auth;

import com.saavan.server.spring.config.GlobalExceptionHandler;
import com.saavan.server.spring.auth.OAuthService;
import com.saavan.server.spring.otp.OtpService;
import com.saavan.server.spring.security.TokenService;
import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private static final String PHONE = "+919000000001";
    private static final String OTP = "123456";

    @Mock
    private OtpService otpService;

    @Mock
    private TokenService tokenService;

    @Mock
    private JdbcTemplate jdbc;

    @Mock
    private OAuthService oauthService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(otpService, tokenService, oauthService, jdbc))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    private static String requestBody(String phone) {
        return "{\"phone\":\"" + phone + "\"}";
    }

    private static String verifyBody(String phone, String otp) {
        return "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\"}";
    }

    private static Map<String, Object> tokenPair(String suffix) {
        return Map.of(
            "accessToken", "access-" + suffix,
            "refreshToken", "refresh-" + suffix,
            "tokenType", "Bearer",
            "expiresIn", 900L);
    }

    @Test
    void requestOtpWithValidPhoneReturns200() throws Exception {
        when(otpService.requestOtp(eq(PHONE), anyString())).thenReturn(Map.of("requestId", 1L, "expiresIn", 300));

        mockMvc.perform(post("/auth/otp/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(PHONE)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.expiresIn").value(300));
    }

    @Test
    void requestOtpWithBadPhoneReturns400() throws Exception {
        mockMvc.perform(post("/auth/otp/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody("abc")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid phone"));
        verifyNoInteractions(otpService);
    }

    @Test
    void requestOtpWithMissingBodyReturns400() throws Exception {
        mockMvc.perform(post("/auth/otp/request")
                .contentType(MediaType.APPLICATION_JSON))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid request body"));
        verifyNoInteractions(otpService);
    }

    @Test
    void verifyOtpWithBadPhoneReturns400() throws Exception {
        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody("123", OTP)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid phone"));
        verifyNoInteractions(otpService);
    }

    @Test
    void verifyOtpWithBadOtpFormatReturns400() throws Exception {
        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, "12ab")))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid otp"));
        verifyNoInteractions(otpService);
    }

    @Test
    void verifyOtpWithInvalidOtpReturns400() throws Exception {
        when(otpService.verifyOtp(eq(PHONE), eq(OTP), anyString()))
            .thenThrow(new IllegalArgumentException("Invalid OTP"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid OTP"));
    }

    @Test
    void verifyOtpWithExpiredOtpReturns409() throws Exception {
        when(otpService.verifyOtp(eq(PHONE), eq(OTP), anyString()))
            .thenThrow(new IllegalStateException("OTP expired"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("OTP expired"));
    }

    @Test
    void verifyOtpWithTooManyAttemptsReturns409() throws Exception {
        when(otpService.verifyOtp(eq(PHONE), eq(OTP), anyString()))
            .thenThrow(new IllegalStateException("Too many attempts"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Too many attempts"));
    }

    @Test
    void verifyOtpWithValidCodeReturnsTokens() throws Exception {
        when(otpService.verifyOtp(eq(PHONE), eq(OTP), anyString())).thenReturn(tokenPair("1"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("access-1"))
            .andExpect(jsonPath("$.refreshToken").value("refresh-1"))
            .andExpect(jsonPath("$.tokenType").value("Bearer"));
    }

    @Test
    void requestOtpIsRateLimitedAfterFiveRequests() throws Exception {
        when(otpService.requestOtp(eq(PHONE), anyString())).thenReturn(Map.of("requestId", 1L, "expiresIn", 300));

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/auth/otp/request")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(requestBody(PHONE)))
                .andExpect(status().isOk());
        }

        mockMvc.perform(post("/auth/otp/request")
                .contentType(MediaType.APPLICATION_JSON)
                .content(requestBody(PHONE)))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.error").value("too many requests, try later"));

        verify(otpService, times(5)).requestOtp(eq(PHONE), anyString());
    }

    @Test
    void verifyOtpIsRateLimitedAfterTenAttempts() throws Exception {
        when(otpService.verifyOtp(eq(PHONE), eq(OTP), anyString())).thenReturn(tokenPair("1"));

        for (int i = 0; i < 10; i++) {
            mockMvc.perform(post("/auth/otp/verify")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content(verifyBody(PHONE, OTP)))
                .andExpect(status().isOk());
        }

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isTooManyRequests())
            .andExpect(jsonPath("$.error").value("too many attempts, try later"));

        verify(otpService, times(10)).verifyOtp(eq(PHONE), eq(OTP), anyString());
    }

    @Test
    void refreshTokenReturnsNewTokenPair() throws Exception {
        when(tokenService.refresh("good-refresh")).thenReturn(tokenPair("2"));

        mockMvc.perform(post("/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"good-refresh\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.accessToken").value("access-2"))
            .andExpect(jsonPath("$.refreshToken").value("refresh-2"));
    }

    @Test
    void refreshTokenWithUnknownTokenReturns401() throws Exception {
        when(tokenService.refresh("bad")).thenThrow(new UnauthorizedException("invalid refresh token"));

        mockMvc.perform(post("/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"bad\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("invalid refresh token"));
    }

    @Test
    void refreshTokenReuseReturns401() throws Exception {
        when(tokenService.refresh("reused")).thenThrow(new UnauthorizedException("refresh token reuse detected"));

        mockMvc.perform(post("/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"reused\"}"))
            .andExpect(status().isUnauthorized())
            .andExpect(jsonPath("$.error").value("refresh token reuse detected"));
    }

    @Test
    void refreshTokenWithBlankTokenReturns400() throws Exception {
        mockMvc.perform(post("/auth/token/refresh")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"\"}"))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("invalid refresh token"));
    }

    @Test
    void logoutRevokesRefreshTokenFamily() throws Exception {
        mockMvc.perform(post("/auth/logout")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"refreshToken\":\"refresh-1\"}"))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.status").value("logged out"));

        verify(tokenService).revokeFamilyByToken("refresh-1");
    }

    @Test
    void logoutAllRequiresAuthentication() {
        AuthController controller = new AuthController(otpService, tokenService, oauthService, jdbc);

        UnauthorizedException ex = org.junit.jupiter.api.Assertions.assertThrows(
            UnauthorizedException.class, () -> controller.logoutAll(null));
        org.junit.jupiter.api.Assertions.assertEquals("authentication required", ex.getMessage());
    }

    @Test
    void logoutAllRevokesAllSessionsOfUser() {
        when(tokenService.revokeAllForPhone(PHONE)).thenReturn(2);
        Jwt jwt = Jwt.withTokenValue("t")
            .header("alg", "RS256")
            .subject(PHONE)
            .build();

        Map<String, Object> result = new AuthController(otpService, tokenService, oauthService, jdbc).logoutAll(jwt);

        org.junit.jupiter.api.Assertions.assertEquals(Map.of("revokedSessions", 2), result);
    }
}
