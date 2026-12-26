package com.saavan.server.spring.security;

import com.nimbusds.jose.JOSEObjectType;
import com.nimbusds.jose.JWSAlgorithm;
import com.nimbusds.jose.JWSHeader;
import com.nimbusds.jose.crypto.RSASSASigner;
import com.nimbusds.jwt.JWTClaimsSet;
import com.nimbusds.jwt.SignedJWT;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.Date;
import java.util.UUID;

@Service
public class JwtService {

    public static final String ISSUER = "saavan";
    public static final String AUDIENCE = "saavan-api";
    public static final long ACCESS_TTL_SECONDS = 900;

    private final KeyService keys;

    public JwtService(KeyService keys) {
        this.keys = keys;
    }

    public String issueAccessToken(String phone) {
        try {
            Instant now = Instant.now();
            JWTClaimsSet claims = new JWTClaimsSet.Builder()
                .issuer(ISSUER)
                .audience(AUDIENCE)
                .subject(phone)
                .issueTime(Date.from(now))
                .notBeforeTime(Date.from(now))
                .expirationTime(Date.from(now.plusSeconds(ACCESS_TTL_SECONDS)))
                .jwtID(UUID.randomUUID().toString())
                .build();
            SignedJWT jwt = new SignedJWT(
                new JWSHeader.Builder(JWSAlgorithm.RS256)
                    .keyID(keys.keyId())
                    .type(JOSEObjectType.JWT)
                    .build(),
                claims);
            jwt.sign(new RSASSASigner(keys.privateKey()));
            return jwt.serialize();
        } catch (Exception e) {
            throw new IllegalStateException("could not create access token", e);
        }
    }
}
