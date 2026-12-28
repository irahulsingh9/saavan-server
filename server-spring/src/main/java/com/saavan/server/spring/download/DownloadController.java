package com.saavan.server.spring.download;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Holds the Android APK download locked until the release time (default 31 Dec 2026, 23:59 IST).
 * Set SAAVAN_APK_UNLOCK_AT to an ISO-8601 timestamp with offset to change the release time.
 */
@RestController
public class DownloadController {

    private static final String DEFAULT_UNLOCK_AT = "2026-12-31T23:59:00+05:30";
    private static final ZoneOffset IST = ZoneOffset.ofHoursMinutes(5, 30);
    private static final DateTimeFormatter LABEL = DateTimeFormatter.ofPattern("d MMM yyyy, h:mm a 'IST'", Locale.ENGLISH);
    private static final String APK_NAME = "saavan-app.apk";
    private static final String DOWNLOAD_NAME = "Saavan.apk";

    private static final Instant UNLOCK_INSTANT = parseUnlockAt(
        System.getenv().getOrDefault("SAAVAN_APK_UNLOCK_AT", DEFAULT_UNLOCK_AT).trim());

    private static Instant parseUnlockAt(String raw) {
        try {
            return OffsetDateTime.parse(raw).toInstant();
        } catch (DateTimeParseException | NullPointerException e) {
            return OffsetDateTime.parse(DEFAULT_UNLOCK_AT).toInstant();
        }
    }

    private static String unlockLabel() {
        return UNLOCK_INSTANT.atOffset(IST).format(LABEL);
    }

    @GetMapping(value = "/api/download/status", produces = MediaType.APPLICATION_JSON_VALUE)
    public Map<String, Object> status() {
        Instant now = Instant.now();
        boolean available = !now.isBefore(UNLOCK_INSTANT);
        long secondsRemaining = Math.max(0, Duration.between(now, UNLOCK_INSTANT).getSeconds());
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("available", available);
        out.put("unlockAt", UNLOCK_INSTANT.toString());
        out.put("unlockLabel", unlockLabel());
        out.put("serverTime", now.toString());
        out.put("secondsRemaining", secondsRemaining);
        out.put("message", available
            ? "Saavan for Android is available to download."
            : "Saavan for Android will be available on " + unlockLabel() + ".");
        return out;
    }

    @GetMapping(value = {"/downloads/" + APK_NAME, "/downloads/" + DOWNLOAD_NAME})
    public ResponseEntity<?> download() {
        Instant now = Instant.now();
        if (now.isBefore(UNLOCK_INSTANT)) {
            Map<String, Object> body = new LinkedHashMap<>();
            body.put("error", "download_not_open");
            body.put("message", "Saavan for Android will be available on " + unlockLabel() + ".");
            body.put("unlockAt", UNLOCK_INSTANT.toString());
            body.put("secondsRemaining", Math.max(0, Duration.between(now, UNLOCK_INSTANT).getSeconds()));
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                .contentType(MediaType.APPLICATION_JSON)
                .body(body);
        }
        Resource apk = new ClassPathResource("static/downloads/" + APK_NAME);
        if (!apk.exists()) {
            return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("error", "apk_not_found", "message", "The APK file is not on the server yet."));
        }
        long length;
        try {
            length = apk.contentLength();
        } catch (Exception e) {
            length = -1;
        }
        ResponseEntity.BodyBuilder builder = ResponseEntity.ok()
            .contentType(MediaType.parseMediaType("application/vnd.android.package-archive"))
            .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + DOWNLOAD_NAME + "\"")
            .header(HttpHeaders.CACHE_CONTROL, "no-store");
        if (length >= 0) builder.contentLength(length);
        return builder.body(apk);
    }
}
