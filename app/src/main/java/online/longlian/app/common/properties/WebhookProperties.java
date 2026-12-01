package online.longlian.app.common.properties;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 组织级 Webhook 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "longlian.webhook")
public class WebhookProperties {

    /**
     * 用于 AES-GCM 加密 Webhook 签名密钥的主密钥文本（生产环境应通过配置注入）。
     */
    private String secretKey = "longlian-oa-webhook-dev-master-key";

    /**
     * 单个组织最多可配置的未删除 Webhook 端点数。
     */
    private int maxEndpointsPerOrg = 10;

    /**
     * 连接超时（毫秒）。
     */
    private int connectTimeoutMs = 3000;

    /**
     * 读取超时（毫秒）。
     */
    private int readTimeoutMs = 10000;

    /**
     * 投递重试及连续失败自动熔断窗口（天）。
     */
    private int maxRetryDays = 7;

    /**
     * 投递日志与领域事件保留天数。
     */
    private int retentionDays = 30;

    /**
     * 是否允许本地调试使用 HTTP、非 443 端口及内网/环回地址（生产与测试服必须保持 false）。
     */
    private boolean allowInsecureLocal = false;
}
