package online.longlian.app.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 两步验证（2FA / MFA）配置项。
 */
@Data
@Component
@ConfigurationProperties(prefix = "longlian.mfa")
public class MfaProperties {

    /**
     * 用于 AES-GCM 加密 TOTP 等敏感凭据的主密钥文本（生产环境应通过环境变量注入）。
     */
    private String secretKey = "longlian-oa-mfa-dev-master-key";

    /**
     * 登录临时挑战凭证有效期（秒）。
     */
    private long challengeTtlSeconds = 300;

    /**
     * 单个登录临时挑战凭证允许的最大连续校验失败次数。
     */
    private int challengeMaxAttempts = 5;

    /**
     * TOTP 绑定初始化状态有效期（秒）。
     */
    private long setupTtlSeconds = 600;

    /**
     * 账号级 2FA 校验失败限流窗口（秒）。
     */
    private long rateLimitWindowSeconds = 900;

    /**
     * 限流窗口内允许的最大失败次数。
     */
    private int rateLimitMaxFailures = 10;

    /**
     * 生成的一次性恢复码数量。
     */
    private int recoveryCodeCount = 8;
}
