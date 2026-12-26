package online.longlian.app.infra.mfa;

import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.ArrayList;
import java.util.HexFormat;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 一次性恢复码生成、规范化与加盐 SHA-256 哈希校验器。
 */
@Component
public class RecoveryCodeGenerator {

    private static final char[] ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789".toCharArray();
    private static final int RAW_LENGTH = 8;
    private static final int SALT_BYTES = 16;
    private static final String HASH_PREFIX = "v1:";

    private final SecureRandom secureRandom = new SecureRandom();

    public List<String> generateCodes(int count) {
        Set<String> unique = new LinkedHashSet<>();
        while (unique.size() < count) {
            unique.add(generateOne());
        }
        return new ArrayList<>(unique);
    }

    public String normalize(String code) {
        if (code == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder(code.length());
        for (int i = 0; i < code.length(); i++) {
            char c = code.charAt(i);
            if (c == '-' || Character.isWhitespace(c)) {
                continue;
            }
            sb.append(Character.toUpperCase(c));
        }
        return sb.toString();
    }

    public String hash(String plainCode) {
        String normalized = normalize(plainCode);
        byte[] salt = new byte[SALT_BYTES];
        secureRandom.nextBytes(salt);
        String saltHex = HexFormat.of().formatHex(salt);
        String digestHex = sha256Hex(saltHex + ":" + normalized);
        return HASH_PREFIX + saltHex + ":" + digestHex;
    }

    public boolean matches(String plainCode, String storedHash) {
        if (plainCode == null || storedHash == null || !storedHash.startsWith(HASH_PREFIX)) {
            return false;
        }
        String body = storedHash.substring(HASH_PREFIX.length());
        int separator = body.indexOf(':');
        if (separator <= 0 || separator >= body.length() - 1) {
            return false;
        }
        String saltHex = body.substring(0, separator);
        String expectedHex = body.substring(separator + 1);
        String normalized = normalize(plainCode);
        if (normalized.length() != RAW_LENGTH) {
            return false;
        }
        String actualHex = sha256Hex(saltHex + ":" + normalized);
        return MessageDigest.isEqual(
                actualHex.getBytes(StandardCharsets.US_ASCII),
                expectedHex.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII)
        );
    }

    private String generateOne() {
        StringBuilder sb = new StringBuilder(RAW_LENGTH + 1);
        for (int i = 0; i < RAW_LENGTH; i++) {
            if (i == 4) {
                sb.append('-');
            }
            sb.append(ALPHABET[secureRandom.nextInt(ALPHABET.length)]);
        }
        return sb.toString();
    }

    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(value.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException exception) { // skipcq: TCV-001 SHA-256 为标准 JDK 算法
            throw new IllegalStateException("SHA-256 算法不可用", exception); // skipcq: TCV-001
        }
    }
}
