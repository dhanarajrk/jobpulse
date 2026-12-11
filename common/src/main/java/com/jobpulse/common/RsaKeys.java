package com.jobpulse.common;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.interfaces.RSAPrivateKey;
import java.security.interfaces.RSAPublicKey;
import java.security.spec.PKCS8EncodedKeySpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.Base64;

/** RSA 2048 signing keys from PEM files, or an ephemeral pair when no paths are set. */
public record RsaKeys(RSAPrivateKey privateKey, RSAPublicKey publicKey) {

    public static RsaKeys loadOrGenerate(String privateKeyPath, String publicKeyPath) {
        boolean hasPrivate = privateKeyPath != null && !privateKeyPath.isBlank();
        boolean hasPublic = publicKeyPath != null && !publicKeyPath.isBlank();
        if (hasPrivate != hasPublic) {
            throw new IllegalStateException("JWT_PRIVATE_KEY_PATH and JWT_PUBLIC_KEY_PATH must be set together.");
        }
        if (!hasPrivate) {
            // shortcut: ephemeral keys, tokens die on restart. Set key paths in prod (docs/auth.md).
            return generate();
        }
        try {
            return new RsaKeys(parsePrivate(Path.of(privateKeyPath)), parsePublic(Path.of(publicKeyPath)));
        } catch (Exception e) {
            throw new IllegalStateException("The JWT key files could not be read.", e);
        }
    }

    private static RsaKeys generate() {
        try {
            KeyPairGenerator generator = KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            KeyPair pair = generator.generateKeyPair();
            return new RsaKeys((RSAPrivateKey) pair.getPrivate(), (RSAPublicKey) pair.getPublic());
        } catch (Exception e) {
            throw new IllegalStateException("An RSA key pair could not be generated.", e);
        }
    }

    private static RSAPrivateKey parsePrivate(Path path) throws Exception {
        String base64 = stripPem(Files.readString(path));
        PKCS8EncodedKeySpec spec = new PKCS8EncodedKeySpec(Base64.getDecoder().decode(base64));
        return (RSAPrivateKey) KeyFactory.getInstance("RSA").generatePrivate(spec);
    }

    public static RSAPublicKey parsePublic(Path path) throws Exception {
        String base64 = stripPem(Files.readString(path));
        X509EncodedKeySpec spec = new X509EncodedKeySpec(Base64.getDecoder().decode(base64));
        return (RSAPublicKey) KeyFactory.getInstance("RSA").generatePublic(spec);
    }

    private static String stripPem(String pem) {
        return pem.replaceAll("-----BEGIN [^-]+-----", "")
                .replaceAll("-----END [^-]+-----", "")
                .replaceAll("\\s", "");
    }
}
