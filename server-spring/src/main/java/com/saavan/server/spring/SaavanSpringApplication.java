package com.saavan.server.spring;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
@RestController
public class SaavanSpringApplication {

    public static void main(String[] args) {
        SpringApplication.run(SaavanSpringApplication.class, args);
    }

    @GetMapping("/health")
    public String health() {
        return "saavan-spring-ok";
    }
}
