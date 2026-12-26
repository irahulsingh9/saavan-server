package com.saavan.server.spring.auth;

import com.saavan.server.spring.config.GlobalExceptionHandler;
import com.saavan.server.spring.otp.OtpService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
class AuthControllerTest {

    private static final String PHONE = "+919000000001";
    private static final String OTP = "123456";

    @Mock
    private OtpService otpService;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthController(otpService))
            .setControllerAdvice(new GlobalExceptionHandler())
            .build();
    }

    private static String requestBody(String phone) {
        return "{\"phone\":\"" + phone + "\"}";
    }

    private static String verifyBody(String phone, String otp) {
        return "{\"phone\":\"" + phone + "\",\"otp\":\"" + otp + "\"}";
    }

    @Test
    void requestOtpWithValidPhoneReturns200() throws Exception {
        when(otpService.requestOtp(PHONE)).thenReturn(Map.of("requestId", 1L, "expiresIn", 300));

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
        when(otpService.verifyOtp(PHONE, OTP)).thenThrow(new IllegalArgumentException("Invalid OTP"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isBadRequest())
            .andExpect(jsonPath("$.error").value("Invalid OTP"));
    }

    @Test
    void verifyOtpWithExpiredOtpReturns409() throws Exception {
        when(otpService.verifyOtp(PHONE, OTP)).thenThrow(new IllegalStateException("OTP expired"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("OTP expired"));
    }

    @Test
    void verifyOtpWhenAlreadyVerifiedReturns409() throws Exception {
        when(otpService.verifyOtp(PHONE, OTP)).thenThrow(new IllegalStateException("Already verified"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Already verified"));
    }

    @Test
    void verifyOtpWithTooManyAttemptsReturns409() throws Exception {
        when(otpService.verifyOtp(PHONE, OTP)).thenThrow(new IllegalStateException("Too many attempts"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isConflict())
            .andExpect(jsonPath("$.error").value("Too many attempts"));
    }

    @Test
    void verifyOtpWithValidCodeReturnsToken() throws Exception {
        when(otpService.verifyOtp(PHONE, OTP)).thenReturn(Map.of("token", "test-token"));

        mockMvc.perform(post("/auth/otp/verify")
                .contentType(MediaType.APPLICATION_JSON)
                .content(verifyBody(PHONE, OTP)))
            .andExpect(status().isOk())
            .andExpect(jsonPath("$.token").value("test-token"));
    }

    @Test
    void requestOtpIsRateLimitedAfterFiveRequests() throws Exception {
        when(otpService.requestOtp(PHONE)).thenReturn(Map.of("requestId", 1L, "expiresIn", 300));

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

        verify(otpService, times(5)).requestOtp(PHONE);
    }

    @Test
    void verifyOtpIsRateLimitedAfterTenAttempts() throws Exception {
        when(otpService.verifyOtp(PHONE, OTP)).thenReturn(Map.of("token", "test-token"));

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

        verify(otpService, times(10)).verifyOtp(PHONE, OTP);
    }
}
