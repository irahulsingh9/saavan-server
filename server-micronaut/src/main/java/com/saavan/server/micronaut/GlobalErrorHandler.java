package com.saavan.server.micronaut;

import io.micronaut.context.annotation.Requires;
import io.micronaut.http.HttpRequest;
import io.micronaut.http.HttpResponse;
import io.micronaut.http.annotation.Produces;
import io.micronaut.http.server.exceptions.ExceptionHandler;
import jakarta.inject.Singleton;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Map;

@Produces
@Singleton
@Requires(classes = {ExceptionHandler.class, HttpRequest.class})
public class GlobalErrorHandler implements ExceptionHandler<Throwable, HttpResponse<?>> {

    private static final Logger log = LoggerFactory.getLogger(GlobalErrorHandler.class);

    @Override
    public HttpResponse<?> handle(HttpRequest request, Throwable e) {
        if (e instanceof RateLimitException) {
            log.warn("Rate limited: {}", e.getMessage());
            return HttpResponse.status(io.micronaut.http.HttpStatus.TOO_MANY_REQUESTS).body(Map.of("error", safe(e.getMessage())));
        }
        if (e instanceof IllegalArgumentException) {
            log.warn("Bad request: {}", e.getMessage());
            return HttpResponse.badRequest(Map.of("error", safe(e.getMessage())));
        }
        if (e instanceof IllegalStateException) {
            log.warn("State error: {}", e.getMessage());
            return HttpResponse.status(io.micronaut.http.HttpStatus.CONFLICT).body(Map.of("error", safe(e.getMessage())));
        }
        log.error("Unexpected error", e);
        return HttpResponse.serverError(Map.of("error", "internal server error"));
    }

    private static String safe(String m) {
        return m == null ? "error" : m;
    }
}
