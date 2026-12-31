package com.saavan.server.spring.site;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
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
        "https://github.com/irahulsingh9/saavan-android/releases/download/v4.3.0/saavan-4.3.0-0f42419.apk";

    @GetMapping({"/privacy", "/privacy/"})
    public String privacy() {
        return "forward:/privacy/index.html";
    }

    @GetMapping({"/preview", "/preview/"})
    public String preview() {
        return "forward:/preview/index.html";
    }

    /** Redirect the website download button to the public GitHub Release APK. */
    @GetMapping("/downloads/saavan-app.apk")
    public ResponseEntity<Void> apk() {
        return ResponseEntity.status(HttpStatus.FOUND)
            .header(HttpHeaders.LOCATION, APK_RELEASE_URL)
            .build();
    }
}
