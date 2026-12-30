package com.saavan.server.spring;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
@RestController
public class SaavanSpringApplication {

    public static void main(String[] args) {
        SpringApplication.run(SaavanSpringApplication.class, args);
    }

    /** Liveness probe: answers as soon as the JVM is up, before the DB is ready. Never cached. */
    @GetMapping("/health")
    public ResponseEntity<String> health() {
        return ResponseEntity.ok()
            .header(HttpHeaders.CACHE_CONTROL, "no-store")
            .body("saavan-spring-ok");
    }
}
