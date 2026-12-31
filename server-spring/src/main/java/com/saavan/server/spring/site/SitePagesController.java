package com.saavan.server.spring.site;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SitePagesController {

    private static final String APK_RELEASE_URL =
        "https://github.com/irahulsingh9/saavan-android/releases/latest/download/saavan-4.3.0.apk";

    @GetMapping({"/privacy", "/privacy/"})
    public String privacy() {
        return "forward:/privacy/index.html";
    }

    @GetMapping({"/preview", "/preview/"})
    public String preview() {
        return "forward:/preview/index.html";
    }

    /** Serves the latest published Saavan Android APK from the GitHub Release. */
    @GetMapping("/downloads/saavan-app.apk")
    public ResponseEntity<Void> apk() {
        return ResponseEntity.status(HttpStatus.FOUND)
            .header(HttpHeaders.LOCATION, APK_RELEASE_URL)
            .build();
    }
}
