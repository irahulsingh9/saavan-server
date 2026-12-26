package com.saavan.server.micronaut;

import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;

import java.sql.Connection;
import java.sql.DriverManager;
import java.util.Map;

@Controller("/ready")
public class ReadyController {
    @Get
    public HttpResponse<?> ready() {
        try (Connection c = DriverManager.getConnection(
                "jdbc:postgresql://127.0.0.1:5432/saavan", "postgres", "saavanpass")) {
            return HttpResponse.ok(Map.of("status", "ready"));
        } catch (Exception e) {
            return HttpResponse.status(io.micronaut.http.HttpStatus.SERVICE_UNAVAILABLE)
                    .body(Map.of("status", "not ready"));
        }
    }
}
