package com.saavan.server.micronaut;

import com.saavan.server.micronaut.otp.OtpService;
import io.micronaut.http.annotation.Body;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Post;

import java.util.Map;

@Controller("/auth")
public class AuthController {

    private final OtpService otpService = new OtpService();

    @Post("/otp/request")
    public Map<String, Object> requestOtp(@Body Map<String, String> body) throws Exception {
        String phone = body.get("phone");
        if (phone == null || phone.isBlank()) throw new IllegalArgumentException("phone required");
        return otpService.requestOtp(phone);
    }

    @Post("/otp/verify")
    public Map<String, Object> verifyOtp(@Body Map<String, String> body) throws Exception {
        String phone = body.get("phone");
        String otp = body.get("otp");
        if (phone == null || otp == null) throw new IllegalArgumentException("phone and otp required");
        return otpService.verifyOtp(phone, otp);
    }
}
