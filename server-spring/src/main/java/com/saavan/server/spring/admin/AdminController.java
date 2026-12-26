package com.saavan.server.spring.admin;

import com.saavan.server.spring.security.UnauthorizedException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

@RestController
public class AdminController {

    private final AdminService admin;

    public AdminController(AdminService admin) {
        this.admin = admin;
    }

    @GetMapping("/api/admin/overview")
    public Map<String, Object> overview(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return admin.overview();
    }

    @GetMapping("/api/admin/users")
    public Object users(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        requireAdmin(key);
        return admin.users();
    }

    @GetMapping("/api/admin/users/{phone}")
    public Map<String, Object> userDetail(@RequestHeader(value = "X-Admin-Key", required = false) String key,
                                          @PathVariable("phone") String phone) {
        requireAdmin(key);
        return admin.userDetail(phone);
    }

    @GetMapping("/api/admin/status")
    public Map<String, Object> status(@RequestHeader(value = "X-Admin-Key", required = false) String key) {
        if (!admin.isConfigured()) {
            return Map.of("configured", false, "ok", false, "message", "Set SAAVAN_ADMIN_KEY on server");
        }
        if (!admin.isAuthorized(key)) {
            return Map.of("configured", true, "ok", false, "message", "Invalid admin key");
        }
        return Map.of("configured", true, "ok", true);
    }

    // App-facing event endpoint (authenticated user). Minimal analytics only.
    @PostMapping("/api/app/events")
    public ResponseEntity<Map<String, Object>> appEvent(@AuthenticationPrincipal Jwt jwt,
                                                        @RequestBody(required = false) Map<String, Object> body) {
        if (jwt == null) throw new UnauthorizedException("authentication required");
        String type = body == null ? null : String.valueOf(body.getOrDefault("type", ""));
        String method = body == null ? null : body.get("method") == null ? null : String.valueOf(body.get("method"));
        if (!"app_open".equals(type)) {
            return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Map.of("error", "unsupported event type"));
        }
        admin.recordEvent(jwt.getSubject(), "app_open", method);
        return ResponseEntity.ok(Map.of("ok", true));
    }

    private void requireAdmin(String key) {
        if (!admin.isConfigured()) {
            throw new UnauthorizedException("admin key not configured");
        }
        if (!admin.isAuthorized(key)) {
            throw new UnauthorizedException("invalid admin key");
        }
    }
}
