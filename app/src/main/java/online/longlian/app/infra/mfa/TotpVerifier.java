package online.longlian.app.infra.mfa;

import org.springframework.stereotype.Component;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URLEncoder;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Locale;
import java.util.OptionalLong;

/**
 * RFC 6238 TOTP 生成与校验器（SHA-1，6 位数字，30 秒周期，容差 ±1 窗口）。
 */
@Component
public class TotpVerifier {

    public static final int PERIOD_SECONDS = 30;
    public static final int DIGITS = 6;
    private static final int SECRET_BYTES = 20;
    private static final int ALLOWED_DRIFT_STEPS = 1;
    private static final int MODULUS = 1_000_000;
    private static final char[] BASE32_ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567".toCharArray();
    private static final int[] BASE32_LOOKUP = new int[128];

    static {
        Arrays.fill(BASE32_LOOKUP, -1);
        for (int i = 0; i < BASE32_ALPHABET.length; i++) {
            BASE32_LOOKUP[BASE32_ALPHABET[i]] = i;
        }
    }

    private final SecureRandom secureRandom = new SecureRandom();

    public String generateSecret() {
        byte[] bytes = new byte[SECRET_BYTES];
        secureRandom.nextBytes(bytes);
        return encodeBase32(bytes);
    }

    public String buildOtpAuthUri(String issuer, String accountName, String base32Secret) {
        String safeIssuer = (issuer == null || issuer.isBlank()) ? "白箱" : issuer.trim();
        String safeAccount = (accountName == null || accountName.isBlank()) ? "account" : accountName.trim();
        String encodedIssuer = encodeUriComponent(safeIssuer);
        String encodedLabel = encodeUriComponent(safeIssuer + ":" + safeAccount);
        return "otpauth://totp/" + encodedLabel
                + "?secret=" + base32Secret
                + "&issuer=" + encodedIssuer
                + "&algorithm=SHA1&digits=" + DIGITS
                + "&period=" + PERIOD_SECONDS;
    }

    /**
     * 校验 6 位动态码，命中时返回对应时间步长（用于调用方做防重放占位）。
     */
    public OptionalLong verify(String base32Secret, String code, long epochSeconds) {
        if (base32Secret == null || code == null) {
            return OptionalLong.empty();
        }
        String normalized = code.trim();
        if (normalized.length() != DIGITS || !normalized.chars().allMatch(Character::isDigit)) {
            return OptionalLong.empty();
        }
        byte[] key = decodeBase32(base32Secret);
        long currentStep = Math.floorDiv(epochSeconds, PERIOD_SECONDS);
        byte[] submittedBytes = normalized.getBytes(StandardCharsets.US_ASCII);
        for (int offset = -ALLOWED_DRIFT_STEPS; offset <= ALLOWED_DRIFT_STEPS; offset++) {
            long candidateStep = currentStep + offset;
            if (candidateStep < 0) {
                continue;
            }
            String expected = generateCodeForStep(key, candidateStep);
            if (MessageDigest.isEqual(submittedBytes, expected.getBytes(StandardCharsets.US_ASCII))) {
                return OptionalLong.of(candidateStep);
            }
        }
        return OptionalLong.empty();
    }

    public String generateCode(String base32Secret, long epochSeconds) {
        byte[] key = decodeBase32(base32Secret);
        return generateCodeForStep(key, Math.floorDiv(epochSeconds, PERIOD_SECONDS));
    }

    public String generateCodeForStep(byte[] key, long timeStep) {
        try {
            byte[] data = ByteBuffer.allocate(8).putLong(timeStep).array();
            Mac mac = Mac.getInstance("HmacSHA1");
            mac.init(new SecretKeySpec(key, "HmacSHA1"));
            byte[] hash = mac.doFinal(data);
            int offset = hash[hash.length - 1] & 0x0F;
            int binary = ((hash[offset] & 0x7F) << 24)
                    | ((hash[offset + 1] & 0xFF) << 16)
                    | ((hash[offset + 2] & 0xFF) << 8)
                    | (hash[offset + 3] & 0xFF);
            int otp = binary % MODULUS;
            return String.format(Locale.ROOT, "%06d", otp);
        } catch (GeneralSecurityException exception) { // skipcq: TCV-001 HmacSHA1 为标准 JDK 算法
            throw new IllegalStateException("TOTP 计算失败", exception); // skipcq: TCV-001
        }
    }

    static String encodeBase32(byte[] data) {
        StringBuilder result = new StringBuilder((data.length * 8 + 4) / 5);
        int buffer = 0;
        int bitsLeft = 0;
        for (byte b : data) {
            buffer = (buffer << 8) | (b & 0xFF);
            bitsLeft += 8;
            while (bitsLeft >= 5) {
                int index = (buffer >> (bitsLeft - 5)) & 0x1F;
                bitsLeft -= 5;
                result.append(BASE32_ALPHABET[index]);
            }
        }
        if (bitsLeft > 0) {
            int index = (buffer << (5 - bitsLeft)) & 0x1F;
            result.append(BASE32_ALPHABET[index]);
        }
        return result.toString();
    }

    static byte[] decodeBase32(String input) {
        String cleaned = input.trim().replace("=", "").replace(" ", "").toUpperCase(Locale.ROOT);
        if (cleaned.isEmpty()) {
            throw new IllegalArgumentException("Base32 密钥为空");
        }
        byte[] output = new byte[cleaned.length() * 5 / 8];
        int buffer = 0;
        int bitsLeft = 0;
        int count = 0;
        for (int i = 0; i < cleaned.length(); i++) {
            char c = cleaned.charAt(i);
            if (c >= BASE32_LOOKUP.length || BASE32_LOOKUP[c] < 0) {
                throw new IllegalArgumentException("非法 Base32 字符: " + c);
            }
            buffer = (buffer << 5) | BASE32_LOOKUP[c];
            bitsLeft += 5;
            if (bitsLeft >= 8) {
                output[count++] = (byte) ((buffer >> (bitsLeft - 8)) & 0xFF);
                bitsLeft -= 8;
            }
        }
        return count == output.length ? output : Arrays.copyOf(output, count);
    }

    private static String encodeUriComponent(String value) {
        return URLEncoder.encode(value, StandardCharsets.UTF_8).replace("+", "%20");
    }
}
