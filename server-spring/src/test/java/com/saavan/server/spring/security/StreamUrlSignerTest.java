package com.saavan.server.spring.security;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class StreamUrlSignerTest {

    private final StreamUrlSigner signer = new StreamUrlSigner("test-stream-secret");

    @Test
    void validSignatureIsAccepted() {
        long expires = Instant.now().getEpochSecond() + 300;
        String sig = signer.sign(1L, expires);

        assertTrue(signer.isValid(1L, expires, sig));
    }

    @Test
    void expiredSignatureIsRejected() {
        long expires = Instant.now().getEpochSecond() - 1;
        String sig = signer.sign(1L, expires);

        assertFalse(signer.isValid(1L, expires, sig));
    }

    @Test
    void signatureForOtherTrackIsRejected() {
        long expires = Instant.now().getEpochSecond() + 300;
        String sig = signer.sign(1L, expires);

        assertFalse(signer.isValid(2L, expires, sig));
    }

    @Test
    void tamperedSignatureIsRejected() {
        long expires = Instant.now().getEpochSecond() + 300;
        String sig = signer.sign(1L, expires);
        String tampered = sig.substring(0, sig.length() - 1) + (sig.endsWith("0") ? "1" : "0");

        assertFalse(signer.isValid(1L, expires, tampered));
    }

    @Test
    void missingOrTooFarFutureExpiryIsRejected() {
        long far = Instant.now().getEpochSecond() + 10000;
        String sig = signer.sign(1L, far);

        assertFalse(signer.isValid(1L, null, sig));
        assertFalse(signer.isValid(1L, far, sig));
        assertFalse(signer.isValid(1L, Instant.now().getEpochSecond() + 300, ""));
    }
}
