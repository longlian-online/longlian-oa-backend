package online.longlian.app.infra.webhook;

import online.longlian.app.common.properties.WebhookProperties;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import javax.crypto.Cipher;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.Base64;

/**
 * Webhook 签名密钥生成器与 AES-GCM 加解密器。
 */
@Component
public class WebhookSecretEncryptor {

    private static final String SECRET_PREFIX = "whsec_";
    private static final int SECRET_RANDOM_BYTES = 32;
    private static final int GCM_IV_LENGTH = 12;
    private static final int GCM_TAG_BITS = 128;

    private static final int MIN_PROD_SECRET_BYTES = 32;

    private final SecretKey aesKey;
    private final SecureRandom secureRandom = new SecureRandom();

    @Autowired
    public WebhookSecretEncryptor(WebhookProperties properties, Environment environment) {
        String rawKey = properties.getSecretKey();
        if (!isDevOrTestEnvironment(environment)) {
            validateProductionSecretKey(rawKey);
        }
        this.aesKey = deriveAesKey(rawKey);
    }

    public WebhookSecretEncryptor(WebhookProperties properties) {
        this.aesKey = deriveAesKey(properties.getSecretKey());
    }

    private static boolean isDevOrTestEnvironment(Environment environment) {
        if (environment == null) {
            return true;
        }
        for (String profile : environment.getActiveProfiles()) {
            if ("dev".equalsIgnoreCase(profile)
                    || "local".equalsIgnoreCase(profile)
                    || "test".equalsIgnoreCase(profile)) {
                return true;
            }
        }
        return false;
    }

    private static void validateProductionSecretKey(String rawKey) {
        if (!StringUtils.hasText(rawKey)
                || WebhookProperties.DEFAULT_DEV_SECRET_KEY.equals(rawKey)
                || rawKey.getBytes(StandardCharsets.UTF_8).length < MIN_PROD_SECRET_BYTES) {
            throw new IllegalStateException(
                    "生产环境必须配置不少于 32 字节且非默认值的 longlian.webhook.secret-key");
        }
    }

    public String generateSecret() {
        byte[] bytes = new byte[SECRET_RANDOM_BYTES];
        secureRandom.nextBytes(bytes);
        return SECRET_PREFIX + Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public String encrypt(String plaintext) {
        try {
            byte[] iv = new byte[GCM_IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] ciphertext = cipher.doFinal(plaintext.getBytes(StandardCharsets.UTF_8));
            ByteBuffer buffer = ByteBuffer.allocate(iv.length + ciphertext.length);
            buffer.put(iv);
            buffer.put(ciphertext);
            return Base64.getEncoder().encodeToString(buffer.array());
        } catch (GeneralSecurityException exception) { // skipcq: TCV-001 AES/GCM 为标准 JDK 算法
            throw new IllegalStateException("Webhook 密钥加密失败", exception); // skipcq: TCV-001
        }
    }

    public String decrypt(String encoded) {
        try {
            byte[] combined = Base64.getDecoder().decode(encoded);
            if (combined.length <= GCM_IV_LENGTH) {
                throw new IllegalStateException("Webhook 密文格式无效");
            }
            byte[] iv = new byte[GCM_IV_LENGTH];
            byte[] ciphertext = new byte[combined.length - GCM_IV_LENGTH];
            System.arraycopy(combined, 0, iv, 0, GCM_IV_LENGTH);
            System.arraycopy(combined, GCM_IV_LENGTH, ciphertext, 0, ciphertext.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, aesKey, new GCMParameterSpec(GCM_TAG_BITS, iv));
            byte[] plaintext = cipher.doFinal(ciphertext);
            return new String(plaintext, StandardCharsets.UTF_8);
        } catch (GeneralSecurityException exception) {
            throw new IllegalStateException("Webhook 密钥解密失败", exception);
        }
    }

    private static SecretKey deriveAesKey(String rawKey) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] keyBytes = digest.digest(rawKey.getBytes(StandardCharsets.UTF_8));
            return new SecretKeySpec(keyBytes, "AES");
        } catch (NoSuchAlgorithmException exception) { // skipcq: TCV-001 SHA-256 为标准 JDK 算法
            throw new IllegalStateException("SHA-256 算法不可用", exception); // skipcq: TCV-001
        }
    }
}
