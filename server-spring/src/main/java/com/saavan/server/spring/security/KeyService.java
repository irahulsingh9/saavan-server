package com.saavan.server.spring.security;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;

@Service
public class KeyService {

    private static final Logger log = LoggerFactory.getLogger(KeyService.class);
    public static final String KEY_ID = "saavan-rsa-1";

    private final RSAPublicKey publicKey;
    private final RSAPrivateKey privateKey;
    private final List<RSAPublicKey> allPublicKeys;

    public KeyService(@Value("${saavan.security.key-dir:security-keys}") String keyDir) {
        Path dir = Path.of(keyDir).toAbsolutePath().normalize();
        try {
            Files.createDirectories(dir);
            Path priv = dir.resolve("jwt-private.pem");
            Path pub = dir.resolve("jwt-public.pem");
            if (Files.isRegularFile(priv) && Files.isRegularFile(pub)) {
                KeyFactory kf = KeyFactory.getInstance("RSA");
                this.privateKey = (RSAPrivateKey) kf.generatePrivate(new PKCS8EncodedKeySpec(readPem(priv)));
                this.publicKey = (RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(readPem(pub)));
            } else {
                KeyPairGenerator gen = KeyPairGenerator.getInstance("RSA");
                gen.initialize(2048);
                KeyPair kp = gen.generateKeyPair();
                this.privateKey = (RSAPrivateKey) kp.getPrivate();
                this.publicKey = (RSAPublicKey) kp.getPublic();
                Files.writeString(priv, toPem("PRIVATE KEY", kp.getPrivate().getEncoded()));
                Files.writeString(pub, toPem("PUBLIC KEY", kp.getPublic().getEncoded()));
                log.warn("Generated new JWT RSA key pair in {}. Keep this folder private.", dir);
            }
        } catch (Exception e) {
            throw new IllegalStateException("Cannot load or create JWT keys in " + dir, e);
        }

        // Old public keys stay valid until their access tokens expire (max 15 minutes).
        List<RSAPublicKey> keys = new ArrayList<>();
        keys.add(this.publicKey);
        try (var files = Files.list(dir)) {
            files.filter(p -> {
                    String n = p.getFileName().toString();
                    return n.startsWith("jwt-public-old-") && n.endsWith(".pem");
                })
                .sorted()
                .forEach(p -> {
                    try {
                        KeyFactory kf = KeyFactory.getInstance("RSA");
                        keys.add((RSAPublicKey) kf.generatePublic(new X509EncodedKeySpec(readPem(p))));
                    } catch (Exception e) {
                        log.warn("Skipping unreadable old public key {}: {}", p.getFileName(), e.getMessage());
                    }
                });
        } catch (Exception e) {
            log.warn("Could not list old public keys in {}: {}", dir, e.getMessage());
        }
        this.allPublicKeys = List.copyOf(keys);
    }

    public RSAPublicKey publicKey() {
        return publicKey;
    }

    public List<RSAPublicKey> allPublicKeys() {
        return allPublicKeys;
    }

    public RSAPrivateKey privateKey() {
        return privateKey;
    }

    public String keyId() {
        return KEY_ID;
    }

    private static byte[] readPem(Path p) throws Exception {
        String s = Files.readString(p, StandardCharsets.UTF_8)
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("-----BEGIN PUBLIC KEY-----", "")
            .replace("-----END PUBLIC KEY-----", "")
            .replaceAll("\\s", "");
        return Base64.getDecoder().decode(s);
    }

    private static String toPem(String type, byte[] der) {
        String b64 = Base64.getMimeEncoder(64, new byte[]{'\n'}).encodeToString(der);
        return "-----BEGIN " + type + "-----\n" + b64 + "\n-----END " + type + "-----\n";
    }
}
