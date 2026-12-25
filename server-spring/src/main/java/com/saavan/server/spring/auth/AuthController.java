package com.saavan.server.spring.auth;

import com.saavan.server.spring.otp.OtpService;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final OtpService otpService;

    public AuthController(OtpService otpService) {
        this.otpService = otpService;
    }

    @PostMapping("/otp/request")
    public Map<String, Object> requestOtp(@RequestBody Map<String, String> body) {
        String phone = body.get("phone");
        if (phone == null || phone.isBlank()) throw new IllegalArgumentException("phone required");
        return otpService.requestOtp(phone);
    }

    @PostMapping("/otp/verify")
    public Map<String, Object> verifyOtp(@RequestBody Map<String, String> body) {
        String phone = body.get("phone");
        String otp = body.get("otp");
        if (phone == null || otp == null) throw new IllegalArgumentException("phone and otp required");
        return otpService.verifyOtp(phone, otp);
    }
}
