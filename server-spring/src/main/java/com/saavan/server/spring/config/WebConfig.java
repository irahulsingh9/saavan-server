package com.saavan.server.spring.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpHeaders;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.HandlerInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Zero-cost cache policy:
 * - Static assets (logos, preview images) can be cached by the browser and Cloudflare edge.
 * - Dynamic API, auth, download-gate and stream-listing responses are never cached so
 *   cold-start status, OTP limits and APK unlock state are always fresh.
 * - Audio bytes (/music/stream) are edge-cacheable by their short-lived signed URL
 *   (see MusicController), avoiding repeated JVM reads on seeks/replays.
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        registry.addResourceHandler("/assets/**")
            .addResourceLocations("classpath:/static/assets/")
            .setCacheControl(org.springframework.http.CacheControl.maxAge(java.time.Duration.ofHours(1))
                .cachePublic());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                String path = request.getRequestURI();
                if (path.equals("/") || path.equals("/index.html")
                        || path.startsWith("/api/") || path.startsWith("/auth/")
                        || path.startsWith("/downloads/") || path.startsWith("/music/tracks")
                        || path.equals("/health") || path.equals("/ready")) {
                    response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
                }
                return true;
            }
        }).addPathPatterns("/**");
    }
}
