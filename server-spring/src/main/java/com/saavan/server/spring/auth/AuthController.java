package com.saavan.server.spring.auth;

import com.saavan.server.spring.config.RateLimitException;
import com.saavan.server.spring.config.RateLimiter;
import com.saavan.server.spring.otp.OtpService;
import com.saavan.server.spring.security.TokenService;
import com.saavan.server.spring.security.UnauthorizedException;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;
import java.util.regex.Pattern;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private static final Pattern PHONE = Pattern.compile("^\\+?[0-9]{7,15}$");
    private static final Pattern OTP = Pattern.compile("^[0-9]{4,8}$");
    private static final long WINDOW_MS = 10 * 60 * 1000L;

    private final OtpService otpService;
    private final TokenService tokenService;
    private final OAuthService oauthService;
    private final org.springframework.jdbc.core.JdbcTemplate jdbc;
    private final RateLimiter requestLimiter = new RateLimiter(5, WINDOW_MS);
    private final RateLimiter verifyLimiter = new RateLimiter(10, WINDOW_MS);
    private final RateLimiter ipRequestLimiter = new RateLimiter(30, WINDOW_MS);
    private final RateLimiter ipVerifyLimiter = new RateLimiter(60, WINDOW_MS);
    private final RateLimiter deviceRequestLimiter = new RateLimiter(10, WINDOW_MS);
    private final RateLimiter deviceVerifyLimiter = new RateLimiter(20, WINDOW_MS);
    private final RateLimiter refreshLimiter = new RateLimiter(60, WINDOW_MS);

    // Set true only behind a trusted reverse proxy that sets X-Forwarded-For.
    @Value("${saavan.security.trusted-proxy:false}")
    private boolean trustedProxy = false;

    public AuthController(OtpService otpService, TokenService tokenService, OAuthService oauthService, org.springframework.jdbc.core.JdbcTemplate jdbc) {
        this.otpService = otpService;
        this.tokenService = tokenService;
        this.oauthService = oauthService;
        this.jdbc = jdbc;
    }

    @PostMapping("/otp/request")
    public Map<String, Object> requestOtp(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String phone = body == null ? null : str(body.get("phone"));
        if (phone == null || !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("invalid phone");
        }
        String ip = clientIp(request);
        String device = deviceId(request);
        // Rate-limit by phone + IP + device to reduce OTP flood/abuse from one source.
        if (!requestLimiter.allow("phone:" + phone)
                || !ipRequestLimiter.allow("ip:" + ip)
                || !deviceRequestLimiter.allow("dev:" + device)) {
            throw new RateLimitException("too many requests, try later");
        }
        return otpService.requestOtp(phone, ip);
    }

    @PostMapping("/otp/verify")
    public Map<String, Object> verifyOtp(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String phone = body == null ? null : str(body.get("phone"));
        String otp = body == null ? null : str(body.get("otp"));
        Long requestId = body == null ? null : parseLong(body.get("requestId"));
        if (phone == null || !PHONE.matcher(phone).matches()) {
            throw new IllegalArgumentException("invalid phone");
        }
        if (otp == null || !OTP.matcher(otp).matches()) {
            throw new IllegalArgumentException("invalid otp");
        }
        String ip = clientIp(request);
        String device = deviceId(request);
        // Rate-limit verify attempts by phone + IP + device to slow brute force.
        if (!verifyLimiter.allow("phone:" + phone)
                || !ipVerifyLimiter.allow("ip:" + ip)
                || !deviceVerifyLimiter.allow("dev:" + device)) {
            throw new RateLimitException("too many attempts, try later");
        }
        return otpService.verifyOtp(phone, otp, ip, requestId);
    }

    @PostMapping("/google")
    public Map<String, Object> googleSignIn(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String idToken = body == null ? null : str(body.get("idToken"));
        if (idToken == null || idToken.isBlank()) {
            throw new IllegalArgumentException("missing id token");
        }
        String email = oauthService.verifyGoogle(idToken);
        // Use email as the user identifier (phone field in token subject)
        String subject = "oauth:google:" + email;
        jdbc.update("INSERT INTO users (phone) VALUES (?) ON CONFLICT (phone) DO NOTHING", subject);
        return tokenService.issue(subject);
    }

    @PostMapping("/facebook")
    public Map<String, Object> facebookSignIn(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String accessToken = body == null ? null : str(body.get("accessToken"));
        if (accessToken == null || accessToken.isBlank()) {
            throw new IllegalArgumentException("missing access token");
        }
        String email = oauthService.verifyFacebook(accessToken);
        String subject = "oauth:facebook:" + email;
        jdbc.update("INSERT INTO users (phone) VALUES (?) ON CONFLICT (phone) DO NOTHING", subject);
        return tokenService.issue(subject);
    }

    @PostMapping("/token/refresh")
    public Map<String, Object> refreshToken(@RequestBody Map<String, Object> body, HttpServletRequest request) {
        String token = body == null ? null : str(body.get("refreshToken"));
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("invalid refresh token");
        }
        if (!refreshLimiter.allow(clientIp(request))) {
            throw new RateLimitException("too many requests, try later");
        }
        return tokenService.refresh(token);
    }

    @PostMapping("/logout")
    public Map<String, Object> logout(@RequestBody Map<String, Object> body) {
        String token = body == null ? null : str(body.get("refreshToken"));
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("invalid refresh token");
        }
        tokenService.revokeFamilyByToken(token);
        return Map.of("status", "logged out");
    }

    @GetMapping("/me")
    public Map<String, Object> me(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new UnauthorizedException("authentication required");
        }
        return Map.of("phone", jwt.getSubject(), "status", "active");
    }

    @PostMapping("/profile")
    public Map<String, Object> updateProfile(@RequestBody Map<String, Object> body, @AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        String name = body == null ? null : str(body.get("name"));
        // Store profile info in app_events as a simple approach
        jdbc.update("INSERT INTO app_events (phone, event_type, method) VALUES (?,?,?)",
            phone, "profile_update", name == null ? "" : name);
        return Map.of("updated", true, "phone", phone);
    }

    @PostMapping("/account/delete")
    public Map<String, Object> deleteAccount(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String phone = jwt.getSubject();
        // Delete user data
        jdbc.update("DELETE FROM listening_history WHERE phone = ?", phone);
        jdbc.update("DELETE FROM app_events WHERE phone = ?", phone);
        jdbc.update("DELETE FROM downloads WHERE phone = ?", phone);
        jdbc.update("DELETE FROM playlists WHERE phone = ?", phone);
        jdbc.update("DELETE FROM user_profiles WHERE phone = ?", phone);
        jdbc.update("DELETE FROM user_preferences WHERE phone = ?", phone);
        jdbc.update("DELETE FROM support_messages WHERE phone = ?", phone);
        jdbc.update("DELETE FROM catalog_plays WHERE phone = ?", phone);
        jdbc.update("DELETE FROM users WHERE phone = ?", phone);
        tokenService.revokeAllForPhone(phone);
        return Map.of("deleted", true);
    }

    @PostMapping("/logout-all")
    public Map<String, Object> logoutAll(@AuthenticationPrincipal Jwt jwt) {
        if (jwt == null) {
            throw new UnauthorizedException("authentication required");
        }
        int revoked = tokenService.revokeAllForPhone(jwt.getSubject());
        return Map.of("revokedSessions", revoked);
    }

    private String clientIp(HttpServletRequest request) {
        if (request == null) return "unknown";
        if (trustedProxy) {
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
        }
        return request.getRemoteAddr();
    }

    private String deviceId(HttpServletRequest request) {
        if (request == null) return "unknown-device";
        String id = request.getHeader("X-Device-Id");
        if (id == null || id.isBlank()) return "unknown-device";
        id = id.trim();
        // Bound length/charset to avoid log/header abuse; keep it as an opaque key only.
        if (id.length() > 128) id = id.substring(0, 128);
        return id.replaceAll("[^A-Za-z0-9._:-]", "_");
    }

    private Long parseLong(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        String s = raw.toString().trim();
        if (s.isEmpty()) return null;
        try {
            return Long.parseLong(s);
        } catch (NumberFormatException e) {
            return null;
        }
    }

    private String str(Object raw) {
        if (raw == null) return null;
        String s = raw.toString();
        return s;
    }
}
