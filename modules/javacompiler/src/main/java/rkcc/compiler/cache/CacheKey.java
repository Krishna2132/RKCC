package rkcc.compiler.cache;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import rkcc.compiler.integration.CompilationRequest;

/**
 * SHA-256 content key. Every input that can change a compilation's output is hashed, each field length-prefixed so that
 * ("ab","c") and ("a","bc") can never produce the same key.
 */
public final class CacheKey {

    /** Bump when the compiler's output for the same input can change (invalidates any persisted keys). */
    static final String SCHEMA = "rkcc-compile-v2";

    private final String hex;

    private CacheKey(String hex) {
        this.hex = hex;
    }

    /** Key for a compilation: source name, source text, optimization level, backend, assembly flag and target architecture. */
    public static CacheKey of(CompilationRequest request) {
        Objects.requireNonNull(request, "request must not be null");
        MessageDigest digest = newDigest();
        update(digest, SCHEMA);
        update(digest, request.sourceName());
        update(digest, request.targetArchitecture());
        digest.update((byte) (request.generateAssembly() ? 1 : 0));
        update(digest, request.optimizationLevel().name());
        digest.update((byte) (request.useTacBackend() ? 1 : 0));
        update(digest, request.sourceCode());
        return new CacheKey(HexFormat.of().formatHex(digest.digest()));
    }

    /** Key over arbitrary parts (used for native build artifacts: assembly text + toolchain identity). */
    public static CacheKey ofParts(String... parts) {
        MessageDigest digest = newDigest();
        update(digest, SCHEMA);
        for (String part : parts) {
            update(digest, part == null ? "" : part);
        }
        return new CacheKey(HexFormat.of().formatHex(digest.digest()));
    }

    /** 64 lowercase hex characters. */
    public String hex() {
        return hex;
    }

    private static void update(MessageDigest digest, String value) {
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        digest.update(new byte[]{
                (byte) (bytes.length >>> 24), (byte) (bytes.length >>> 16), (byte) (bytes.length >>> 8), (byte) bytes.length});
        digest.update(bytes);
    }

    private static MessageDigest newDigest() {
        try {
            return MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", e);
        }
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof CacheKey k && k.hex.equals(hex);
    }

    @Override
    public int hashCode() {
        return hex.hashCode();
    }

    @Override
    public String toString() {
        return "CacheKey[" + hex.substring(0, 12) + "...]";
    }
}
