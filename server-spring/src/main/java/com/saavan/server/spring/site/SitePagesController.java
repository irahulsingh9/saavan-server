package com.saavan.server.spring.site;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@Controller
public class SitePagesController {

    @GetMapping({"/privacy", "/privacy/"})
    public String privacy() {
        return "forward:/privacy/index.html";
    }

    @GetMapping({"/preview", "/preview/"})
    public String preview() {
        return "forward:/preview/index.html";
    }

    /** APK download stays closed until the Android app is fully ready. */
    @GetMapping("/downloads/saavan-app.apk")
    public ResponseEntity<String> apk() {
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
            .header("Content-Type", "text/plain; charset=utf-8")
            .body("Saavan APK is not available yet. It will open soon on https://saavan-server.onrender.com");
    }
}
