package com.saavan.server.spring.admin;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.Map;

/** Public endpoint the Android app checks for updates (in-app update banner + APK download). */
@RestController
public class AppVersionController {

    @Value("${saavan.app.version-code:40500}")
    private int versionCode;

    @Value("${saavan.app.version-name:4.5.0}")
    private String versionName;

    @Value("${saavan.app.apk-url:/downloads/saavan-app.apk}")
    private String apkUrl;

    @Value("${saavan.app.notes:Stable playback with iTunes preview fallback, Figma-matched login and sign-up, safe-area fix for all Android phones, real Recently played, and curated World Top 50 podcasts.}")
    private String notes;

    @GetMapping("/api/app/version")
    public Map<String, Object> version() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("versionCode", versionCode);
        out.put("versionName", versionName);
        out.put("apkUrl", apkUrl);
        out.put("notes", notes);
        out.put("force", false);
        return out;
    }
}
