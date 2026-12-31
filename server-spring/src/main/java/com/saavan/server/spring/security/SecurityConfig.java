package com.saavan.server.spring.security;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.web.AuthenticationEntryPoint;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;

import java.util.List;

@Configuration
@EnableWebSecurity
public class SecurityConfig {

    private static final String[] PUBLIC_PATHS = {
        "/", "/index.html", "/logo.png", "/assets/**", "/robots.txt", "/sitemap.xml",
        "/site.webmanifest", "/downloads/**", "/preview", "/preview/", "/preview/**",
        "/privacy", "/privacy/", "/privacy/**",
        "/admin", "/admin/", "/admin/**", "/api/admin/**",
        "/api/assistant/**", "/api/ai/chat", "/api/site/**", "/api/catalog/**",
        "/api/lyrics", "/api/lyrics/**", "/api/app/**",
        "/auth/otp/request", "/auth/otp/verify", "/auth/google", "/auth/facebook",
        "/auth/token/refresh", "/auth/logout",
        "/health", "/ready", "/music/stream/**"
    };

    private void applyHeaders(HttpSecurity h) throws Exception {
        h.headers(x -> {
            x.frameOptions(f -> f.deny());
            x.contentTypeOptions(c -> {});
            x.referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
            x.addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Opener-Policy", "same-origin"));
            x.addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin"));
            x.httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).preload(true).maxAgeInSeconds(31536000));
            x.contentSecurityPolicy(c -> c.policyDirectives(
                "default-src 'none'; style-src 'unsafe-inline' https://fonts.googleapis.com; script-src 'unsafe-inline'; img-src 'self' data: https:; media-src 'self' https:; font-src https://fonts.gstatic.com; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"));
            x.permissionsPolicy(p -> p.policy("camera=(), microphone=(), geolocation=(), payment=(), usb=()"));
        });
    }

    // Public paths: no JWT authentication attempted, so a stale/invalid Bearer token
    // sent by a client cannot turn a permitted request into a 401.
    @Bean
    @Order(1)
    public SecurityFilterChain publicChain(HttpSecurity http) throws Exception {
        http
            .securityMatcher(PUBLIC_PATHS)
            .csrf(csrf -> csrf.disable())
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable())
            .logout(l -> l.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.anyRequest().permitAll());
        applyHeaders(http);
        return http.build();
    }

    @Bean
    @Order(2)
    public SecurityFilterChain protectedChain(HttpSecurity http, JwtDecoder jwtDecoder) throws Exception {
        AuthenticationEntryPoint json401 = (request, response, ex) -> {
            response.setStatus(401);
            response.setContentType("application/json");
            response.getWriter().write("{\"error\":\"authentication required\"}");
        };

        http
            .csrf(csrf -> csrf.disable())
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable())
            .logout(l -> l.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(a -> a.anyRequest().authenticated())
            .oauth2ResourceServer(o -> o
                .jwt(j -> j.decoder(jwtDecoder))
                .authenticationEntryPoint(json401))
            .exceptionHandling(e -> e
                .authenticationEntryPoint(json401)
                .accessDeniedHandler((request, response, ex) -> {
                    response.setStatus(403);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\":\"access denied\"}");
                }))
            .headers(h -> {
                h.frameOptions(f -> f.deny());
                h.contentTypeOptions(c -> {});
                h.referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN));
                h.addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Opener-Policy", "same-origin"));
                h.addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin"));
                h.httpStrictTransportSecurity(hsts -> hsts.includeSubDomains(true).preload(true).maxAgeInSeconds(31536000));
                h.contentSecurityPolicy(c -> c.policyDirectives(
                    "default-src 'none'; style-src 'unsafe-inline' https://fonts.googleapis.com; script-src 'unsafe-inline'; img-src 'self' data: https:; media-src 'self' https:; font-src https://fonts.gstatic.com; connect-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'"));
                h.permissionsPolicy(p -> p.policy("camera=(), microphone=(), geolocation=(), payment=(), usb=()"));
            });
        return http.build();
    }

    @Bean
    public JwtDecoder jwtDecoder(KeyService keys) {
        OAuth2TokenValidator<Jwt> audience = token ->
            token.getAudience() != null && token.getAudience().contains(JwtService.AUDIENCE)
                ? OAuth2TokenValidatorResult.success()
                : OAuth2TokenValidatorResult.failure(
                    new OAuth2Error("invalid_token", "The required audience is missing", null));
        OAuth2TokenValidator<Jwt> validator = new DelegatingOAuth2TokenValidator<>(
            new JwtTimestampValidator(),
            new JwtIssuerValidator(JwtService.ISSUER),
            audience);

        // Accept tokens signed by the current key or by any rotated old public key.
        List<JwtDecoder> decoders = keys.allPublicKeys().stream().map(pub -> {
            NimbusJwtDecoder d = NimbusJwtDecoder.withPublicKey(pub).build();
            d.setJwtValidator(validator);
            return (JwtDecoder) d;
        }).toList();

        return token -> {
            JwtException last = null;
            for (JwtDecoder decoder : decoders) {
                try {
                    return decoder.decode(token);
                } catch (JwtException e) {
                    last = e;
                }
            }
            throw last != null ? last : new JwtException("invalid token");
        };
    }
}
