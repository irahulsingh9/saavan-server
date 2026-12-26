package com.saavan.server.spring.auth;

import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import com.saavan.server.spring.otp.OtpService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{7,15}$");
    private static final Pattern OTP = Pattern.compile("^[0-9]{4,8}$");
    private final OtpService otpService;
    private final RateLimiter requestLimiter = new RateLimiter(5, 10 * 60 * 1000L);
    private final RateLimiter verifyLimiter = new RateLimiter(10, 10 * 60 * 1000L);

    public AuthController(OtpService otpService) {
        this.otpService = otpService;
    }

    @PostMapping("/otp/request")
    public Map<String, Object> requestOtp(@RequestBody Map<String, String> body) {
        String phone = body == null ? null : body.get("phone");
        if (phone == null || !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("invalid phone");
        }
        if (!requestLimiter.allow(phone)) {
            throw new RateLimitException("too many requests, try later");
        }
        return otpService.requestOtp(phone);
    }

    @PostMapping("/otp/verify")
    public Map<String, Object> verifyOtp(@RequestBody Map<String, String> body) {
        String phone = body == null ? null : body.get("phone");
        String otp = body == null ? null : body.get("otp");
        if (phone == null || !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("invalid phone");
        }
        if (otp == null || !OTP.matcher(otp).matches()) {
            throw new IllegalArgumentException("invalid otp");
        }
        if (!verifyLimiter.allow(phone)) {
            throw new RateLimitException("too many attempts, try later");
        }
        return otpService.verifyOtp(phone, otp);
    }
}
