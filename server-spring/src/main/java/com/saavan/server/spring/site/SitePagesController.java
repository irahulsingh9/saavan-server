package com.saavan.server.spring.site;

import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SitePagesController {

    /**
     * Latest installable debug-signed build (v4.3.0 + phone/Google/Facebook auth via
     * Credential Manager, runtime English/Hindi switching, live synced lyrics).
     * Kept on the GitHub Release so the server never has to store the binary itself.
     */
    private static final String APK_RELEASE_URL =
        "https://github.com/irahulsingh9/saavan-android/releases/latest/download/saavan-app.apk";
    private static final String LOCAL_APK = "static/downloads/saavan-app.apk";

    @GetMapping({"/privacy", "/privacy/"})
    public String privacy() {
        return "forward:/privacy/index.html";
    }

    @GetMapping({"/preview", "/preview/"})
    public String preview() {
        return "forward:/preview/index.html";
    }

    /** Serves the latest signed release APK stored on the server (falls back to GitHub Release). */
    @GetMapping("/downloads/saavan-app.apk")
    public ResponseEntity<?> apk() {
        Resource local = new ClassPathResource(LOCAL_APK);
        if (local.exists()) {
            return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/vnd.android.package-archive"))
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"saavan-4.5.0.apk\"")
                .header(HttpHeaders.CACHE_CONTROL, "public, max-age=300")
                .body(local);
        }
        return ResponseEntity.status(HttpStatus.FOUND)
            .header(HttpHeaders.LOCATION, APK_RELEASE_URL)
            .build();
    }
}
